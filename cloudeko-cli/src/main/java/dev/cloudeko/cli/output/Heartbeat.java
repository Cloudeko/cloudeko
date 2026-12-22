package dev.cloudeko.cli.output;

import dev.cloudeko.model.ResourceAddress;
import io.vertx.core.Vertx;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.aesh.command.invocation.CommandInvocation;

final class Heartbeat {

  private static final String PLANNING = "planning";
  private static final String APPLYING = "applying";

  private final CommandInvocation invocation;
  private final Vertx vertx;
  private final Duration interval;
  private final TextStyle style;
  private final Map<ResourceAddress, Long> startsByAddress = new LinkedHashMap<>();
  private String phase;
  private long phaseStart;
  private long timer = -1;

  Heartbeat(CommandInvocation invocation, Vertx vertx, Duration interval, TextStyle style) {
    this.invocation = invocation;
    this.vertx = vertx;
    this.interval = interval;
    this.style = style;
  }

  synchronized void beginPlan() {
    begin(PLANNING);
  }

  synchronized void beginApply() {
    begin(APPLYING);
  }

  synchronized boolean isApplying() {
    return APPLYING.equals(phase);
  }

  synchronized void start(ResourceAddress address) {
    startsByAddress.put(address, System.nanoTime());
    schedule();
  }

  synchronized void finish(ResourceAddress address) {
    startsByAddress.remove(address);
    if (startsByAddress.isEmpty() && !PLANNING.equals(phase)) {
      cancel();
    }
  }

  synchronized void end() {
    phase = null;
    startsByAddress.clear();
    cancel();
  }

  private void begin(String started) {
    phase = started;
    phaseStart = System.nanoTime();
    schedule();
  }

  private void schedule() {
    if (timer < 0) {
      timer = vertx.setPeriodic(interval.toMillis(), _ -> beat());
    }
  }

  private void cancel() {
    if (timer >= 0) {
      vertx.cancelTimer(timer);
      timer = -1;
    }
  }

  private synchronized void beat() {
    if (phase == null || timer < 0) {
      return;
    }
    long now = System.nanoTime();
    String resources = startsByAddress.entrySet()
        .stream()
        .map(entry -> entry.getKey() + " (" + Duration.ofNanos(now - entry.getValue()).toSeconds() + "s)")
        .collect(Collectors.joining(", "));
    invocation.println(style.paint(Color.DIM, "  still " + phase + " after " + Duration.ofNanos(now - phaseStart)
        .toSeconds() + "s" + (resources.isEmpty() ? "" : ": " + resources)));
  }
}
