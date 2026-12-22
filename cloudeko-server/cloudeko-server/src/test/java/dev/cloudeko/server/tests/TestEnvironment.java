package dev.cloudeko.server.tests;

import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.Secret;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.plan.Target;
import dev.cloudeko.update.Package;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Promise;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

final class TestEnvironment implements Environment {

  private final String name;
  private final List<String> calls = new CopyOnWriteArrayList<>();
  private final List<Handler<Progress>> progressHandlers = new CopyOnWriteArrayList<>();
  private final List<Plan> appliedPlans = new CopyOnWriteArrayList<>();
  private final List<Promise<ApplyResult>> applies = new CopyOnWriteArrayList<>();
  private volatile Future<List<Package>> updates = Future.succeededFuture(List.of());
  private volatile Future<Plan> plan = Future.succeededFuture(new Plan());
  private volatile ResourceChange beginning;

  TestEnvironment(String name) {
    this.name = name;
  }

  List<String> getCalls() {
    return calls;
  }

  List<Handler<Progress>> getProgressHandlers() {
    return progressHandlers;
  }

  List<Plan> getAppliedPlans() {
    return appliedPlans;
  }

  Promise<ApplyResult> getApply() {
    return applies.getLast();
  }

  TestEnvironment setUpdates(Future<List<Package>> updates) {
    this.updates = updates;
    return this;
  }

  TestEnvironment setPlan(Future<Plan> plan) {
    this.plan = plan;
    return this;
  }

  TestEnvironment setBeginning(ResourceChange beginning) {
    this.beginning = beginning;
    return this;
  }

  void install(String name, String version) {
    calls.add("install " + name + " " + version);
  }

  void rollback(String name) {
    calls.add("rollback " + name);
  }

  Future<Plan> update() {
    calls.add("update");
    return plan;
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public EnvironmentMode getMode() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Target getTarget() {
    throw new UnsupportedOperationException();
  }

  @Override
  public String getFolder() {
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder plan() {
    return new TestPlanBuilder(this);
  }

  @Override
  public Future<ApplyResult> apply(Plan plan) {
    calls.add("apply");
    appliedPlans.add(plan);
    Promise<ApplyResult> apply = Promise.promise();
    applies.add(apply);
    if (beginning != null) {
      progressHandlers.forEach(handler -> handler.handle(new Progress.ChangeStarted(beginning)));
    }
    return apply.future();
  }

  @Override
  public Environment progressHandler(Handler<Progress> handler) {
    progressHandlers.add(handler);
    return this;
  }

  @Override
  public Workload workload(String name) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<List<Workload>> workloads() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Secret secret(String name) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<List<String>> secrets() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<List<Package>> updates() {
    calls.add("updates");
    return updates;
  }

  @Override
  public Future<Map<String, String>> files(ResourceAddress address) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Void> start() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Void> stop() {
    throw new UnsupportedOperationException();
  }
}
