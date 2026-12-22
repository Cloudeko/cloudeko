package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class LiveWatcher {

  private static final long INTERVAL_MILLISECONDS = 1000;

  private final Vertx vertx;
  private final EnvironmentInternal environment;
  private final boolean isLive;
  private final Map<ResourceAddress, String> fingerprints = new HashMap<>();
  private Plan planned;
  private Map<ResourceAddress, String> plannedFingerprints = Map.of();
  private long timer = -1;
  private Future<Void> checking = Future.succeededFuture();

  LiveWatcher(Vertx vertx, EnvironmentInternal environment, boolean isLive) {
    this.vertx = vertx;
    this.environment = environment;
    this.isLive = isLive;
  }

  Future<Plan> planned(Plan plan, Map<ResourceAddress, String> read) {
    planned = plan;
    plannedFingerprints = Map.copyOf(read);
    return Future.succeededFuture(plan);
  }

  Future<ApplyResult> applied(Plan plan, ApplyResult result) {
    if (plan == planned) {
      fingerprints.putAll(plannedFingerprints);
    }
    if (isLive && timer < 0) {
      timer = vertx.setPeriodic(INTERVAL_MILLISECONDS, _ -> check());
    }
    return Future.succeededFuture(result);
  }

  Future<Void> stop() {
    if (timer >= 0) {
      vertx.cancelTimer(timer);
      timer = -1;
    }
    return checking.otherwiseEmpty();
  }

  private void check() {
    if (!checking.isComplete()) {
      return;
    }
    OperationProgress progress = environment.progress();
    checking = environment.fingerprints()
        .transform(read -> read.succeeded() ? apply(read.result()) : progress.<Void> fail(read.cause()));
  }

  private Future<Void> apply(Map<ResourceAddress, String> read) {
    List<ResourceAddress> changed = read.keySet()
        .stream()
        .filter(address -> fingerprints.containsKey(address) && !read.get(address).equals(fingerprints.get(address)))
        .toList();
    fingerprints.putAll(read);
    if (changed.isEmpty()) {
      return Future.succeededFuture();
    }
    PlanBuilder plan = environment.plan();
    changed.forEach(plan::only);
    return plan.update().compose(update -> update.isEmpty() ? Future.succeededFuture()
        : environment.apply(update).mapEmpty());
  }
}
