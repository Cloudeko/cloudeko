package dev.cloudeko.cli.output;

import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import java.time.Duration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.aesh.command.invocation.CommandInvocation;

public final class ProgressPrinter implements Handler<Progress> {

  private static final double NANOSECONDS_PER_SECOND = 1e9;
  private static final int ACTION_WIDTH = "restarted".length();
  private static final int DURATION_WIDTH = "12.0s".length();

  private final CommandInvocation invocation;
  private final TextStyle style;
  private final PlanPrinter planPrinter;
  private final Heartbeat heartbeat;
  private final Set<Throwable> printedFailures = new HashSet<>();
  private int changes;
  private int width;

  public ProgressPrinter(CommandInvocation invocation, Vertx vertx, Duration interval, TextStyle style) {
    this.invocation = invocation;
    this.style = style;
    this.planPrinter = new PlanPrinter(invocation, style);
    this.heartbeat = new Heartbeat(invocation, vertx, interval, style);
  }

  @Override
  public synchronized void handle(Progress progress) {
    switch (progress) {
      case Progress.PlanStarted started -> {
        printedFailures.clear();
        invocation.println("Planning " + started.environment() + "...");
        heartbeat.beginPlan();
      }
      case Progress.ResourcePlanning planning -> heartbeat.start(planning.address());
      case Progress.ResourcePlanned planned -> heartbeat.finish(planned.address());
      case Progress.PlanFinished finished -> {
        heartbeat.end();
        Plan plan = finished.plan();
        changes = plan.getChanges().size();
        width = plan.getChanges().stream().mapToInt(change -> change.getAddress().toString().length()).max().orElse(0);
        planPrinter.print(plan);
      }
      case Progress.ChangeStarted started -> {
        if (!heartbeat.isApplying()) {
          invocation.println("Applying " + changes + " changes...");
          heartbeat.beginApply();
        }
        heartbeat.start(started.change().getAddress());
      }
      case Progress.ChangeFinished finished -> {
        heartbeat.finish(finished.change().getAddress());
        print(finished);
      }
      case Progress.ApplyFinished finished -> {
        heartbeat.end();
        invocation.println("Applied " + finished.result().getChanges().size() + " changes in " + style.paint(Color.DIM,
            seconds(finished.took())) + ". The state is at serial " + finished.result().getSerial() + ".");
      }
      case Progress.OperationFailed failed -> {
        heartbeat.end();
        if (printedFailures.add(failed.failure())) {
          System.err.println("failed: " + failed.failure().getMessage());
        }
      }
    }
  }

  public synchronized boolean hasPrinted(Throwable failure) {
    return printedFailures.contains(failure);
  }

  private void print(Progress.ChangeFinished finished) {
    ResourceChange change = finished.change();
    Throwable failure = finished.failure();
    String status = failure == null ? style.paint(Color.GREEN, "ok") + "    " : style.paint(Color.RED, "failed");
    String action = failure != null ? "failed" : switch (change.getAction()) {
      case CREATE -> "created";
      case UPDATE -> "updated";
      case REPLACE -> "replaced";
      case RESTART -> "restarted";
      case DELETE -> "deleted";
    };
    String address = change.getAddress().toString();
    String took = seconds(finished.took());
    String line = "  " + status + "  " + address + " ".repeat(Math.max(width - address.length(), 0)) + "   " + action
        + " ".repeat(ACTION_WIDTH - action.length() + 1) + " ".repeat(Math.max(DURATION_WIDTH - took.length(), 0))
        + style.paint(Color.DIM, took);
    if (failure == null) {
      invocation.println(line);
      return;
    }
    printedFailures.add(failure);
    invocation.println(line + ": " + (failure.getCause() == null ? failure.getMessage()
        : failure.getCause().getMessage()));
  }

  private String seconds(Duration took) {
    return String.format(Locale.ROOT, "%.1fs", took.toNanos() / NANOSECONDS_PER_SECOND);
  }
}
