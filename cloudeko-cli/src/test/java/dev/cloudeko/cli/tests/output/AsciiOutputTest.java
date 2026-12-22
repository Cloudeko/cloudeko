package dev.cloudeko.cli.tests.output;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.output.LogFormat;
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
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.aesh.command.invocation.CommandInvocation;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class AsciiOutputTest {

  private static final Duration INTERVAL = Duration.ofMillis(50);
  private static final Duration TIMEOUT = Duration.ofSeconds(10);
  private static final Duration TOOK = Duration.ofMillis(1234);

  private final List<ResourceChange> changes = Stream.of(ChangeAction.values())
      .map(action -> new ResourceChange().setAction(action)
          .setAddress(new ResourceAddress("workloads." + action.name().toLowerCase(Locale.ROOT)))
          .setReasons(action == ChangeAction.RESTART ? List.of("workloads.weather") : List.of("env"))
          .setBefore(new JsonObject().put("env", "(sensitive)"))
          .setAfter(new JsonObject().put("env", new JsonObject().put("PORT", "8081"))))
      .toList();

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void printsOnlyAsciiForEveryEvent(boolean isColored, Console console, CommandInvocation invocation, Vertx vertx)
      throws InterruptedException, TimeoutException {
    ProgressPrinter printer = new ProgressPrinter(invocation, vertx, INTERVAL, new TextStyle(isColored));

    printer.handle(new Progress.PlanStarted("dev"));
    console.awaitOutput("still planning", TIMEOUT);
    printer.handle(new Progress.ResourcePlanning(changes.getFirst().getAddress()));
    printer.handle(new Progress.ResourcePlanned(changes.getFirst().getAddress(), changes.getFirst(), TOOK));
    printer.handle(new Progress.PlanFinished(new Plan().setEnvironment("dev").setChanges(changes), TOOK));
    changes.forEach(change -> printer.handle(new Progress.ChangeStarted(change)));
    console.awaitOutput("still applying", TIMEOUT);
    printer.handle(new Progress.ChangeFinished(changes.getFirst(), TOOK, null));
    printer.handle(new Progress.ChangeFinished(changes.getLast(), TOOK, new IllegalStateException("exited with 1")));
    printer.handle(new Progress.OperationFailed(new IllegalStateException("workloads.delete failed"), TOOK));
    printer.handle(new Progress.ApplyFinished(new ApplyResult().setChanges(changes).setSerial(18), TOOK));

    assertThat(console.output()).contains("+", "~", "-/+", "r", "ok", "failed", "Applied", " -> ").matches(
        "\\p{ASCII}*");
    assertThat(console.error()).contains("failed: ").matches("\\p{ASCII}*");
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void formatsLogLinesInAscii(boolean isColored) {
    LogFormat format = new LogFormat(new TextStyle(isColored));
    format.add(List.of("weather", "frontend"));

    String standardOutput = format.format(new LogLine().setWorkload("weather").setStream(LogStream.STDOUT).setText(
        "GET /weather 200 538 ms"));
    String standardError = format.format(new LogLine().setWorkload("frontend").setStream(LogStream.STDERR).setText(
        "<-- GET /api/"));

    assertThat(standardOutput).matches("\\p{ASCII}*");
    assertThat(standardError).matches("\\p{ASCII}*");
  }
}
