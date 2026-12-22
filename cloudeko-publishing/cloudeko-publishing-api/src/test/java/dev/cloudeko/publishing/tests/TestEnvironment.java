package dev.cloudeko.publishing.tests;

import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.Secret;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.update.Package;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class TestEnvironment implements Environment {

  private final Map<ResourceAddress, Map<String, String>> files = new HashMap<>();
  private final List<ResourceAddress> needed = new ArrayList<>();

  TestEnvironment putFiles(String address, Map<String, String> entries) {
    files.put(new ResourceAddress(address), entries);
    return this;
  }

  List<ResourceAddress> getNeeded() {
    return needed;
  }

  @Override
  public String getName() {
    return "production";
  }

  @Override
  public EnvironmentMode getMode() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Target getTarget() {
    return new Target().addLabel("env", "production").addLabel("os", "linux");
  }

  @Override
  public String getFolder() {
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder plan() {
    return new TestPlanBuilder(needed);
  }

  @Override
  public Future<ApplyResult> apply(Plan plan) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Environment progressHandler(Handler<Progress> handler) {
    throw new UnsupportedOperationException();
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
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Map<String, String>> files(ResourceAddress address) {
    Map<String, String> entries = files.get(address);
    return entries == null ? Future.failedFuture(new IllegalArgumentException(address + " is not a resource in the "
        + "state of the environment, so it has no files.")) : Future.succeededFuture(entries);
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
