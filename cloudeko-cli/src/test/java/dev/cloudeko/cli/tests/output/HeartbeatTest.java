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
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.aesh.command.invocation.CommandInvocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class HeartbeatTest {

  private static final Duration INTERVAL = Duration.ofMillis(100);
  private static final Duration TIMEOUT = Duration.ofSeconds(10);
  private static final Duration TOOK = Duration.ofMillis(100);
  private static final long QUIET_MILLISECONDS = 500;

  private final ResourceChange java = new ResourceChange().setAction(ChangeAction.CREATE).setAddress(
      new ResourceAddress("artifacts.java")).setReasons(List.of());
  private final ResourceChange jar = new ResourceChange().setAction(ChangeAction.CREATE).setAddress(
      new ResourceAddress("builds.weather-jar")).setReasons(List.of());

  private ProgressPrinter printer(CommandInvocation invocation, Vertx vertx, boolean isColored) {
    return new ProgressPrinter(invocation, vertx, INTERVAL, new TextStyle(isColored));
  }

  private String quietOutput(Console console) throws InterruptedException {
    String printed = console.output();
    Thread.sleep(QUIET_MILLISECONDS);
    assertThat(console.output()).isEqualTo(printed);
    return printed;
  }

  @Test
  void namesEachChangeThatRunsLongerThanTheInterval(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeStarted(jar));

    console.awaitOutput("  still applying after 0s: artifacts.java (0s), builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.ApplyFinished(new ApplyResult(), TOOK));
  }

  @Test
  void saysThatThePlanIsStillRunning(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));

    console.awaitOutput("Planning dev...\n  still planning after 0s\n", TIMEOUT);
    printer.handle(new Progress.PlanFinished(new Plan(), TOOK));
  }

  @Test
  void namesEachResourceThatPlansLongerThanTheInterval(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.ResourcePlanning(java.getAddress()));
    printer.handle(new Progress.ResourcePlanning(jar.getAddress()));

    console.awaitOutput("  still planning after 0s: artifacts.java (0s), builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.PlanFinished(new Plan(), TOOK));
  }

  @Test
  void dropsAResourceOnceItIsPlanned(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);
    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.ResourcePlanning(java.getAddress()));
    printer.handle(new Progress.ResourcePlanning(jar.getAddress()));
    console.awaitOutput("artifacts.java (0s), builds.weather-jar (0s)\n", TIMEOUT);

    printer.handle(new Progress.ResourcePlanned(java.getAddress(), java, TOOK));

    console.awaitOutput("  still planning after 0s: builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.PlanFinished(new Plan(), TOOK));
  }

  @Test
  void keepsSayingThatThePlanRunsOnceEveryResourceIsPlanned(Console console, CommandInvocation invocation,
      Vertx vertx) throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);
    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.ResourcePlanning(java.getAddress()));
    console.awaitOutput("artifacts.java (0s)\n", TIMEOUT);

    printer.handle(new Progress.ResourcePlanned(java.getAddress(), null, TOOK));

    console.awaitOutput("(0s)\n  still planning after 0s\n", TIMEOUT);
    printer.handle(new Progress.PlanFinished(new Plan(), TOOK));
  }

  @Test
  void countsTheSecondsSinceEachResourceStartedPlanning(Console console, CommandInvocation invocation,
      Vertx vertx) throws InterruptedException, TimeoutException {
    ProgressPrinter printer = new ProgressPrinter(invocation, vertx, Duration.ofMillis(1100), new TextStyle(false));
    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.ResourcePlanning(java.getAddress()));

    Thread.sleep(600);
    printer.handle(new Progress.ResourcePlanning(jar.getAddress()));

    console.awaitOutput("  still planning after 1s: artifacts.java (1s), builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.PlanFinished(new Plan(), TOOK));
  }

  @Test
  void namesOnlyTheChangesStillInProgress(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);
    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeStarted(jar));
    console.awaitOutput("artifacts.java (0s), builds.weather-jar (0s)\n", TIMEOUT);

    printer.handle(new Progress.ChangeFinished(java, TOOK, null));

    console.awaitOutput("  still applying after 0s: builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.ChangeFinished(jar, TOOK, null));
  }

  @Test
  void countsTheSecondsSinceTheApplyAndEachChangeStarted(Console console, CommandInvocation invocation,
      Vertx vertx) throws InterruptedException, TimeoutException {
    ProgressPrinter printer = new ProgressPrinter(invocation, vertx, Duration.ofMillis(1100), new TextStyle(false));
    printer.handle(new Progress.ChangeStarted(java));

    Thread.sleep(600);
    printer.handle(new Progress.ChangeStarted(jar));

    console.awaitOutput("  still applying after 1s: artifacts.java (1s), builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.ApplyFinished(new ApplyResult(), TOOK));
  }

  @Test
  void stopsOnceNoChangeIsInProgress(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);
    printer.handle(new Progress.ChangeStarted(java));
    console.awaitOutput("still applying", TIMEOUT);

    printer.handle(new Progress.ChangeFinished(java, TOOK, null));

    assertThat(quietOutput(console)).endsWith("  ok      artifacts.java   created    0.1s\n");
  }

  @Test
  void printsNothingWhenEachChangeEndsWithinTheInterval(Console console, CommandInvocation invocation,
      Vertx vertx) throws InterruptedException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeFinished(java, TOOK, null));

    assertThat(quietOutput(console)).doesNotContain("still");
  }

  @Test
  void stopsWhenThePlanIsMade(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.PlanFinished(new Plan().setEnvironment("dev"), TOOK));

    assertThat(quietOutput(console)).isEqualTo("Planning dev...\nNo changes.\n");
  }

  @Test
  void stopsWhenThePlanFails(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.OperationFailed(new IllegalStateException("broken"), TOOK));

    assertThat(quietOutput(console)).isEqualTo("Planning dev...\n");
  }

  @Test
  void stopsWhenTheApplyFails(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ChangeStarted(jar));
    printer.handle(new Progress.OperationFailed(new IllegalStateException("broken"), TOOK));

    assertThat(quietOutput(console)).isEqualTo("Applying 0 changes...\n");
  }

  @Test
  void stopsWhenTheApplyEnds(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.ChangeStarted(java));
    printer.handle(new Progress.ApplyFinished(new ApplyResult().setSerial(3), TOOK));

    assertThat(quietOutput(console)).isEqualTo("Applying 0 changes...\nApplied 0 changes in 0.1s. The state is at "
        + "serial 3.\n");
  }

  @Test
  void startsAgainForTheNextApply(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);
    printer.handle(new Progress.PlanStarted("dev"));
    printer.handle(new Progress.PlanFinished(new Plan().setEnvironment("dev"), TOOK));

    printer.handle(new Progress.ChangeStarted(jar));

    console.awaitOutput("  still applying after 0s: builds.weather-jar (0s)\n", TIMEOUT);
    printer.handle(new Progress.ApplyFinished(new ApplyResult(), TOOK));
  }

  @Test
  void dimsItsLinesInColors(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, true);

    printer.handle(new Progress.ChangeStarted(java));

    console.awaitOutput("\u001B[2m  still applying after 0s: artifacts.java (0s)\u001B[0m\n", TIMEOUT);
    printer.handle(new Progress.ApplyFinished(new ApplyResult(), TOOK));
  }

  @Test
  void printsPlainLinesWithoutColors(Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = printer(invocation, vertx, false);

    printer.handle(new Progress.ChangeStarted(java));

    console.awaitOutput("still applying", TIMEOUT);
    printer.handle(new Progress.ApplyFinished(new ApplyResult(), TOOK));
    assertThat(console.output()).doesNotContain("\u001B[");
  }
}
