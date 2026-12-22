package dev.cloudeko.cli.tests.output;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.output.ProgressPrinter;
import dev.cloudeko.cli.output.TextStyle;
import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.List;
import org.aesh.command.invocation.CommandInvocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class ApplyOutputTest {

  private static final Duration QUIET = Duration.ofHours(1);

  private final ResourceChange java = new ResourceChange().setAction(ChangeAction.CREATE).setAddress(
      new ResourceAddress("artifacts.java")).setReasons(List.of());
  private final ResourceChange frontend = new ResourceChange().setAction(ChangeAction.REPLACE).setAddress(
      new ResourceAddress("workloads.frontend")).setReasons(List.of("dir")).setBefore(new JsonObject().put("dir",
          "/srv/old"))
      .setAfter(new JsonObject().put("dir", "/srv/new"));
  private final ResourceChange weather = new ResourceChange().setAction(ChangeAction.UPDATE).setAddress(
      new ResourceAddress("workloads.weather")).setReasons(List.of("env")).setBefore(new JsonObject().put("env",
          new JsonObject().put("PORT", "8081")))
      .setAfter(new JsonObject().put("env", new JsonObject().put("PORT",
          "8083")));

  private ProgressPrinter planned(CommandInvocation invocation, Vertx vertx, boolean isColored) {
    ProgressPrinter printer = new ProgressPrinter(invocation, vertx, QUIET, new TextStyle(isColored));
    printer.handle(new Progress.PlanFinished(new Plan().setEnvironment("dev").setChanges(List.of(java, frontend, weather)),
        Duration.ofMillis(100)));
    return printer;
  }

  private String lastLine(Console console) {
    return console.output().lines().reduce((_, last) -> last).orElseThrow();
  }

  @Test
  void printsApplyingWithTheChangesOfThePlanOnceWhenTheFirstChangeStarts(Console console,
      CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    String plan = console.output();

    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeStarted(frontend));

    assertThat(console.output()).isEqualTo(plan + "Applying 3 changes...\n");
  }

  @Test
  void printsEachChangeWithItsStatusAddressActionAndDuration(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    printer.handle(new Progress.ChangeStarted(frontend));
    printer.handle(new Progress.ChangeStarted(weather));

    printer.handle(new Progress.ChangeFinished(frontend, Duration.ofMillis(100), null));
    printer.handle(new Progress.ChangeFinished(weather, Duration.ofSeconds(12), new IllegalStateException(
        "workloads.weather failed: not ready after 60s", new IllegalStateException("not ready after 60s"))));

    assertThat(console.output()).endsWith("""
        Applying 3 changes...
          ok      workloads.frontend   replaced   0.1s
          failed  workloads.weather    failed    12.0s: not ready after 60s
        """);
  }

  @Test
  void padsEachAddressToTheWidestAddressOfThePlan(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);

    printer.handle(new Progress.ChangeFinished(java, Duration.ofMillis(2300), null));

    assertThat(lastLine(console)).isEqualTo("  ok      artifacts.java       created    2.3s");
  }

  @Test
  void padsAnAddressWiderThanThePlanToItsOwnWidth(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    ResourceChange wide = new ResourceChange().setAction(ChangeAction.CREATE).setAddress(new ResourceAddress(
        "workloads.migrate-weather-database")).setReasons(List.of());

    printer.handle(new Progress.ChangeFinished(wide, Duration.ofMillis(400), null));

    assertThat(lastLine(console)).isEqualTo("  ok      workloads.migrate-weather-database   created    0.4s");
  }

  @Test
  void padsEveryAddressToItsOwnWidthBeforeAnyPlan(Console console, CommandInvocation invocation, Vertx vertx) {
    new ProgressPrinter(invocation, vertx, QUIET, new TextStyle(false)).handle(new Progress.ChangeFinished(weather,
        Duration.ofMillis(100), null));

    assertThat(console.output()).isEqualTo("  ok      workloads.weather   updated    0.1s\n");
  }

  @ParameterizedTest
  @CsvSource({ "CREATE, 'created  '", "UPDATE, 'updated  '", "REPLACE, 'replaced '", "RESTART, restarted",
      "DELETE, 'deleted  '" })
  void saysWhatHappenedToTheResourceInThePastTense(ChangeAction action, String happened, Console console,
      CommandInvocation invocation, Vertx vertx) {
    new ProgressPrinter(invocation, vertx, QUIET, new TextStyle(false)).handle(new Progress.ChangeFinished(
        new ResourceChange().setAction(action).setAddress(new ResourceAddress("workloads.web")).setReasons(List.of()),
        Duration.ofMillis(100), null));

    assertThat(console.output()).isEqualTo("  ok      workloads.web   " + happened + "  0.1s\n");
  }

  @ParameterizedTest
  @CsvSource({ "0, '  0.0s'", "49, '  0.0s'", "50, '  0.1s'", "999, '  1.0s'", "12000, ' 12.0s'",
      "123456, ' 123.5s'" })
  void writesEachDurationInSecondsWithOneDecimalAndNoSpace(long milliseconds, String written, Console console,
      CommandInvocation invocation, Vertx vertx) {
    new ProgressPrinter(invocation, vertx, QUIET, new TextStyle(false)).handle(new Progress.ChangeFinished(java,
        Duration.ofMillis(milliseconds), null));

    assertThat(console.output()).isEqualTo("  ok      artifacts.java   created  " + written + "\n");
  }

  @Test
  void printsTheMessageOfAFailureWithoutACause(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);

    printer.handle(new Progress.ChangeFinished(weather, Duration.ofMillis(100), new IllegalStateException(
        "the lock is held")));

    assertThat(lastLine(console)).isEqualTo("  failed  workloads.weather    failed     0.1s: the lock is held");
  }

  @Test
  void printsTheFailureOfAChangeOnlyOnItsLine(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    IllegalStateException failure = new IllegalStateException("workloads.weather failed: exited with 3",
        new IllegalStateException("exited with 3"));

    printer.handle(new Progress.ChangeStarted(weather));
    printer.handle(new Progress.ChangeFinished(weather, Duration.ofMillis(100), failure));
    printer.handle(new Progress.OperationFailed(failure, Duration.ofMillis(200)));

    assertThat(lastLine(console)).isEqualTo("  failed  workloads.weather    failed     0.1s: exited with 3");
    assertThat(console.output()).containsOnlyOnce("exited with 3");
    assertThat(console.error()).isEmpty();
    assertThat(printer.hasPrinted(failure)).isTrue();
  }

  @Test
  void printsTheFailureOfAnApplyThatNoChangeShowsOnStandardError(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    IllegalStateException failure = new IllegalStateException("Another apply holds the lock /data/state.lock.");

    printer.handle(new Progress.OperationFailed(failure, Duration.ofMillis(200)));

    assertThat(console.error()).isEqualTo("failed: Another apply holds the lock /data/state.lock.\n");
    assertThat(printer.hasPrinted(failure)).isTrue();
  }

  @Test
  void printsTheFailureOfAnApplyWhenAnotherChangeFailedBeforeIt(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    IllegalStateException failure = new IllegalStateException("the state was not written");

    printer.handle(new Progress.ChangeFinished(java, Duration.ofMillis(100), new IllegalStateException("exited")));
    printer.handle(new Progress.OperationFailed(failure, Duration.ofMillis(200)));

    assertThat(console.error()).isEqualTo("failed: the state was not written\n");
  }

  @Test
  void printsHowManyChangesTheApplyMadeHowLongItTookAndTheSerial(Console console, CommandInvocation invocation,
      Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);

    printer.handle(new Progress.ApplyFinished(new ApplyResult().setChanges(List.of(java, frontend, weather)).setSerial(18),
        Duration.ofMillis(300)));

    assertThat(lastLine(console)).isEqualTo("Applied 3 changes in 0.3s. The state is at serial 18.");
  }

  @Test
  void printsAWholeApply(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = new ProgressPrinter(invocation, vertx, QUIET, new TextStyle(false));

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.PlanFinished(new Plan().setEnvironment("dev").setChanges(List.of(frontend, weather)),
        Duration.ofMillis(50)));
    printer.handle(new Progress.ChangeStarted(frontend));
    printer.handle(new Progress.ChangeFinished(frontend, Duration.ofMillis(100), null));
    printer.handle(new Progress.ChangeStarted(weather));
    printer.handle(new Progress.ChangeFinished(weather, Duration.ofMillis(200), null));
    printer.handle(new Progress.ApplyFinished(new ApplyResult().setChanges(List.of(frontend, weather)).setSerial(18),
        Duration.ofMillis(300)));

    assertThat(console.output()).isEqualTo("""
        Planning dev...
          -/+ workloads.frontend (dir)
              dir: /srv/old -> /srv/new
          ~ workloads.weather (env)
              env: {"PORT":"8081"} -> {"PORT":"8083"}
        Plan for dev: 1 to update, 1 to replace
        Applying 2 changes...
          ok      workloads.frontend   replaced   0.1s
          ok      workloads.weather    updated    0.2s
        Applied 2 changes in 0.3s. The state is at serial 18.
        """);
  }

  @Test
  void printsApplyingAgainForTheNextApply(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeFinished(java, Duration.ofMillis(100), null));
    printer.handle(new Progress.ApplyFinished(new ApplyResult().setChanges(List.of(java)).setSerial(1), Duration.ofMillis(
        100)));

    printer.handle(new Progress.ChangeStarted(frontend));

    assertThat(console.output()).endsWith("The state is at serial 1.\nApplying 3 changes...\n");
  }

  @Test
  void printsApplyingAgainAfterAFailedApply(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);
    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.OperationFailed(new IllegalStateException("the lock is held"), Duration.ofMillis(100)));

    printer.handle(new Progress.ChangeStarted(java));

    assertThat(console.output()).endsWith("Applying 3 changes...\nApplying 3 changes...\n");
  }

  @Test
  void paintsTheStatusGreenOrRedAndTheDurationsDim(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, true);
    String plan = console.output();

    printer.handle(new Progress.ChangeFinished(java, Duration.ofMillis(100), null));
    printer.handle(new Progress.ChangeFinished(weather, Duration.ofMillis(12000), new IllegalStateException("exited")));
    printer.handle(new Progress.ApplyFinished(new ApplyResult().setSerial(2), Duration.ofMillis(300)));

    assertThat(console.output().substring(plan.length())).isEqualTo(
        "  \u001B[32mok\u001B[0m      artifacts.java       created    \u001B[2m0.1s\u001B[0m\n"
            + "  \u001B[31mfailed\u001B[0m  workloads.weather    failed    \u001B[2m12.0s\u001B[0m: exited\n"
            + "Applied 0 changes in \u001B[2m0.3s\u001B[0m. The state is at serial 2.\n");
  }

  @Test
  void printsNoColorsWithoutThem(Console console, CommandInvocation invocation, Vertx vertx) {
    ProgressPrinter printer = planned(invocation, vertx, false);

    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeFinished(java, Duration.ofMillis(100), null));
    printer.handle(new Progress.ChangeFinished(weather, Duration.ofMillis(100), new IllegalStateException("exited")));
    printer.handle(new Progress.ApplyFinished(new ApplyResult().setSerial(2), Duration.ofMillis(300)));

    assertThat(console.output()).doesNotContain("\u001B[");
  }
}
