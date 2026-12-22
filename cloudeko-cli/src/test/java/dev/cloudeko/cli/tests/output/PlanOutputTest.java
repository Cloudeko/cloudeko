package dev.cloudeko.cli.tests.output;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.output.ProgressPrinter;
import dev.cloudeko.cli.output.TextStyle;
import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.aesh.command.invocation.CommandInvocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class PlanOutputTest {

  private static final Duration QUIET = Duration.ofHours(1);
  private static final Duration TOOK = Duration.ofMillis(300);

  private ProgressPrinter printer(CommandInvocation invocation, Vertx vertx, boolean isColored) {
    return new ProgressPrinter(invocation, vertx, QUIET, new TextStyle(isColored));
  }

  private ResourceChange change(ChangeAction action, String address, String... reasons) {
    return new ResourceChange().setAction(action).setAddress(new ResourceAddress(address)).setReasons(List.of(
        reasons));
  }

  private Progress.PlanFinished planned(String environment, ResourceChange... changes) {
    return new Progress.PlanFinished(new Plan().setEnvironment(environment).setChanges(List.of(changes)), TOOK);
  }

  @Test
  void printsPlanningWithTheEnvironmentWhenThePlanStarts(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.ResourcePlanned(new ResourceAddress("artifacts.java"), null, TOOK));

    assertThat(console.output()).isEqualTo("Planning dev...\n");
  }

  @Test
  void printsNothingWhenAResourceStartsPlanning(Console console, CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, false).handle(new Progress.ResourcePlanning(new ResourceAddress("artifacts.java")));

    assertThat(console.output()).isEmpty();
  }

  @Test
  void printsNothingForAResourceItPlanned(Console console, CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, false).handle(new Progress.ResourcePlanned(new ResourceAddress("artifacts.java"), change(
        ChangeAction.CREATE, "artifacts.java"), TOOK));

    assertThat(console.output()).isEmpty();
  }

  @Test
  void printsPlanningAgainForTheNextPlan(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(planned("dev"));
    printer.handle(new Progress.PlanStarted("dev"));

    assertThat(console.output()).isEqualTo("Planning dev...\nNo changes.\nPlanning dev...\n");
  }

  @Test
  void printsPlanningAgainAfterAFailedPlan(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("staging"));
    printer.handle(new Progress.OperationFailed(new IllegalStateException("broken"), TOOK));
    printer.handle(new Progress.PlanStarted("staging"));

    assertThat(console.output()).isEqualTo("Planning staging...\nPlanning staging...\n");
  }

  @Test
  void printsTheFailureOfAPlanOnStandardError(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);
    IllegalStateException failure = new IllegalStateException("workloads.web reads var.port, which has no value");

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.OperationFailed(failure, TOOK));

    assertThat(console.output()).isEqualTo("Planning dev...\n");
    assertThat(console.error()).isEqualTo("failed: workloads.web reads var.port, which has no value\n");
    assertThat(printer.hasPrinted(failure)).isTrue();
  }

  @Test
  void hasNotPrintedAFailureItWasNotSent(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.OperationFailed(new IllegalStateException("broken"), TOOK));

    assertThat(printer.hasPrinted(new IllegalStateException("broken"))).isFalse();
  }

  @Test
  void showsTheOldAndNewValueOfEachKeyThatCausesAnUpdate(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ResourceChange updated = change(ChangeAction.UPDATE, "artifacts.weather", "url").setBefore(new JsonObject().put(
        "url", "https://releases.example.com/weather/1.1.0/weather.jar")).setAfter(new JsonObject().put("url",
            "https://releases.example.com/weather/1.2.0/weather.jar"));

    printer(invocation, vertx, false).handle(planned("dev", updated));

    assertThat(console.output()).isEqualTo(
        """
              ~ artifacts.weather (url)
                  url: https://releases.example.com/weather/1.1.0/weather.jar -> https://releases.example.com/weather/1.2.0/weather.jar
            Plan for dev: 1 to update
            """);
  }

  @Test
  void showsTheOldAndNewValueOfEachKeyThatCausesAReplacement(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ResourceChange replaced = change(ChangeAction.REPLACE, "workloads.frontend", "dir", "env").setBefore(
        new JsonObject().put("dir", "/data/sha256/3644/files").put("env", new JsonObject().put("PORT", "8082"))
            .put("run", "always"))
        .setAfter(new JsonObject().put("dir", "/data/sha256/4593/files").put("env",
            new JsonObject().put("PORT", "8083")).put("run", "always"));

    printer(invocation, vertx, false).handle(planned("dev", replaced));

    assertThat(console.output()).isEqualTo("""
          -/+ workloads.frontend (dir, env)
              dir: /data/sha256/3644/files -> /data/sha256/4593/files
              env: {"PORT":"8082"} -> {"PORT":"8083"}
        Plan for dev: 1 to replace
        """);
  }

  @Test
  void showsASensitiveValueAsSensitive(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange updated = change(ChangeAction.UPDATE, "workloads.weather", "env").setBefore(new JsonObject().put(
        "env", "(sensitive)")).setAfter(new JsonObject().put("env", "(sensitive)"));

    printer(invocation, vertx, false).handle(planned("dev", updated));

    assertThat(console.output()).contains("      env: (sensitive) -> (sensitive)\n");
  }

  @Test
  void showsAValueOnlyAnApplyKnowsAsKnownAfterApply(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange replaced = change(ChangeAction.REPLACE, "workloads.frontend", "dir").setBefore(new JsonObject()
        .put("dir", "/data/sha256/3644/files")).setAfter(new JsonObject().put("dir", "(known after apply)"))
        .setUnknownKeys(Set.of("dir"));

    printer(invocation, vertx, false).handle(planned("dev", replaced));

    assertThat(console.output()).contains("      dir: /data/sha256/3644/files -> (known after apply)\n");
  }

  @Test
  void showsNoneForAKeyWithNoValueBefore(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange updated = change(ChangeAction.UPDATE, "workloads.weather", "stop").setBefore(new JsonObject().put(
        "run", "always")).setAfter(new JsonObject().put("run", "always").put("stop", "10s"));

    printer(invocation, vertx, false).handle(planned("dev", updated));

    assertThat(console.output()).contains("      stop: (none) -> 10s\n");
  }

  @Test
  void showsNoneForAKeyThatIsGone(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange updated = change(ChangeAction.UPDATE, "workloads.weather", "stop").setBefore(new JsonObject().put(
        "stop", "10s")).setAfter(new JsonObject());

    printer(invocation, vertx, false).handle(planned("dev", updated));

    assertThat(console.output()).contains("      stop: 10s -> (none)\n");
  }

  @Test
  void showsNoneForEveryValueBeforeWhenTheChangeHasNone(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ResourceChange replaced = change(ChangeAction.REPLACE, "workloads.web", "run").setAfter(new JsonObject().put(
        "run", "once"));

    printer(invocation, vertx, false).handle(planned("dev", replaced));

    assertThat(console.output()).contains("      run: (none) -> once\n");
  }

  @Test
  void encodesAChangedValueThatIsNotOneLineOfText(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange updated = change(ChangeAction.UPDATE, "workloads.weather", "command", "script").setBefore(
        new JsonObject().put("command", new JsonArray().add("java")).put("script", "a")).setAfter(
            new JsonObject()
                .put("command", new JsonArray().add("java").add("-jar")).put("script", "a\nb"));

    printer(invocation, vertx, false).handle(planned("dev", updated));

    assertThat(console.output()).contains("      command: [\"java\"] -> [\"java\",\"-jar\"]\n",
        "      script: a -> \"a\\nb\"\n");
  }

  @Test
  void showsNoKeyOfARestart(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange restarted = change(ChangeAction.RESTART, "workloads.proxy", "workloads.frontend").setBefore(
        new JsonObject().put("run", "always")).setAfter(new JsonObject().put("run", "always"));

    printer(invocation, vertx, false).handle(planned("dev", restarted));

    assertThat(console.output()).isEqualTo("""
          r workloads.proxy (depends on workloads.frontend)
        Plan for dev: 1 to restart
        """);
  }

  @Test
  void printsNoChangesForAnEmptyPlan(Console console, CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, false).handle(planned("dev"));

    assertThat(console.output()).isEqualTo("No changes.\n");
  }

  @ParameterizedTest
  @CsvSource({ "CREATE, +", "UPDATE, ~", "REPLACE, -/+", "RESTART, r", "DELETE, -" })
  void printsTheSymbolOfEachAction(ChangeAction action, String symbol, Console console,
      CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, false).handle(planned("dev", change(action, "workloads.web")));

    assertThat(console.output()).startsWith("  " + symbol + " workloads.web\n");
  }

  @Test
  void showsEveryKeyOfACreatedResourceUnderIt(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange created = change(ChangeAction.CREATE, "artifacts.java").setAfter(new JsonObject().put("url",
        "https://example.com/java.tar.gz").put("strip", 1));

    printer(invocation, vertx, false).handle(planned("dev", created));

    assertThat(console.output()).isEqualTo("""
          + artifacts.java
              url: https://example.com/java.tar.gz
              strip: 1
        Plan for dev: 1 to create
        """);
  }

  @Test
  void namesTheKeysThatCauseAnUpdateAfterTheAddress(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange updated = change(ChangeAction.UPDATE, "workloads.weather", "env", "ready").setBefore(
        new JsonObject().put("env", "a").put("ready", "b")).setAfter(
            new JsonObject().put("env", "c").put("ready",
                "d"));

    printer(invocation, vertx, false).handle(planned("dev", updated));

    assertThat(console.output()).startsWith("  ~ workloads.weather (env, ready)\n");
  }

  @Test
  void namesTheKeysThatCauseAReplacementAfterTheAddress(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ResourceChange replaced = change(ChangeAction.REPLACE, "workloads.frontend", "dir").setBefore(new JsonObject()
        .put("dir", "/srv/old")).setAfter(new JsonObject().put("dir", "/srv/frontend"));

    printer(invocation, vertx, false).handle(planned("dev", replaced));

    assertThat(console.output()).startsWith("  -/+ workloads.frontend (dir)\n");
  }

  @Test
  void printsAReplacementThatNoKeyCausesWithoutParentheses(Console console, CommandInvocation invocation,
      Vertx vertx) {
    printer(invocation, vertx, false).handle(planned("dev", change(ChangeAction.REPLACE, "workloads.web")));

    assertThat(console.output()).isEqualTo("  -/+ workloads.web\nPlan for dev: 1 to replace\n");
  }

  @Test
  void namesWhatARestartDependsOn(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange restarted = change(ChangeAction.RESTART, "workloads.frontend", "workloads.weather",
        "workloads.state").setAfter(new JsonObject().put("run", "always"));

    printer(invocation, vertx, false).handle(planned("dev", restarted));

    assertThat(console.output()).isEqualTo("""
          r workloads.frontend (depends on workloads.weather, workloads.state)
        Plan for dev: 1 to restart
        """);
  }

  @Test
  void showsNoKeyOfADeletedResource(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange deleted = change(ChangeAction.DELETE, "artifacts.old").setBefore(new JsonObject().put("url",
        "https://example.com/old.zip"));

    printer(invocation, vertx, false).handle(planned("dev", deleted));

    assertThat(console.output()).isEqualTo("  - artifacts.old\nPlan for dev: 1 to delete\n");
  }

  @Test
  void encodesACreatedValueThatIsNotOneLineOfText(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange created = change(ChangeAction.CREATE, "workloads.weather").setAfter(new JsonObject().put(
        "command", new JsonArray().add("java").add("-jar")).put("script", "a\nb"));

    printer(invocation, vertx, false).handle(planned("dev", created));

    assertThat(console.output()).contains("      command: [\"java\",\"-jar\"]\n", "      script: \"a\\nb\"\n");
  }

  @Test
  void namesOnlyTheActionsThatHaveChanges(Console console, CommandInvocation invocation, Vertx vertx) {
    ResourceChange[] creates = Collections.nCopies(15, change(ChangeAction.CREATE, "artifacts.java")).toArray(
        ResourceChange[]::new);

    printer(invocation, vertx, false).handle(planned("dev", creates));

    assertThat(console.output()).endsWith("\nPlan for dev: 15 to create\n");
  }

  @Test
  void countsTheActionsInTheOrderOfCreateUpdateReplaceRestartDelete(Console console,
      CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, false).handle(planned("dev", change(ChangeAction.RESTART, "workloads.frontend",
        "workloads.weather"), change(ChangeAction.REPLACE, "workloads.weather"),
        change(ChangeAction.RESTART,
            "workloads.client", "workloads.weather")));

    assertThat(console.output()).endsWith("\nPlan for dev: 1 to replace, 2 to restart\n");
  }

  @Test
  void countsEveryAction(Console console, CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, false).handle(planned("production", Stream.of(ChangeAction.values())
        .map(action -> change(action, "workloads.web"))
        .toArray(ResourceChange[]::new)));

    assertThat(console.output()).endsWith(
        "\nPlan for production: 1 to create, 1 to update, 1 to replace, 1 to restart, 1 to delete\n");
  }

  @Test
  void printsAWholePlan(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(planned("dev", change(ChangeAction.CREATE, "artifacts.java").setAfter(new JsonObject().put("url",
        "https://example.com/java.tar.gz")), change(ChangeAction.UPDATE, "workloads.weather", "env")
            .setBefore(
                new JsonObject().put("env", "a"))
            .setAfter(new JsonObject().put("env", "b")),
        change(
            ChangeAction.REPLACE, "workloads.frontend", "dir").setBefore(new JsonObject().put("dir", "/old"))
            .setAfter(new JsonObject().put("dir", "/new")),
        change(ChangeAction.RESTART, "workloads.proxy",
            "workloads.frontend"),
        change(ChangeAction.DELETE, "artifacts.old")));

    assertThat(console.output()).isEqualTo("""
        Planning dev...
          + artifacts.java
              url: https://example.com/java.tar.gz
          ~ workloads.weather (env)
              env: a -> b
          -/+ workloads.frontend (dir)
              dir: /old -> /new
          r workloads.proxy (depends on workloads.frontend)
          - artifacts.old
        Plan for dev: 1 to create, 1 to update, 1 to replace, 1 to restart, 1 to delete
        """);
  }

  @ParameterizedTest
  @CsvSource({ "CREATE, 32, +", "UPDATE, 33, ~", "REPLACE, 35, -/+", "RESTART, 36, r", "DELETE, 31, -" })
  void paintsTheSymbolOfEachActionInColors(ChangeAction action, int code, String symbol, Console console,
      CommandInvocation invocation, Vertx vertx) {
    printer(invocation, vertx, true).handle(planned("dev", change(action, "workloads.web")));

    assertThat(console.output()).startsWith("  \u001B[" + code + "m" + symbol + "\u001B[0m workloads.web\n");
  }

  @Test
  void printsNoColorsWithoutThem(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(planned("dev", Stream.of(ChangeAction.values())
        .map(action -> change(action, "workloads.web", "env"))
        .toArray(ResourceChange[]::new)));

    assertThat(console.output()).doesNotContain("\u001B[");
  }
}
