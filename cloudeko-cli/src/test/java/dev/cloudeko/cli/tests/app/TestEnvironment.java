package dev.cloudeko.cli.tests.app;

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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

final class TestEnvironment implements Environment {

  private final AtomicInteger stops = new AtomicInteger();
  private final CountDownLatch stopped = new CountDownLatch(1);
  private volatile Future<Void> stop = Future.succeededFuture();

  int getStops() {
    return stops.get();
  }

  CountDownLatch getStopped() {
    return stopped;
  }

  TestEnvironment setStop(Future<Void> stop) {
    this.stop = stop;
    return this;
  }

  @Override
  public Future<Void> stop() {
    stops.incrementAndGet();
    stopped.countDown();
    return stop;
  }

  @Override
  public Future<Void> start() {
    throw new UnsupportedOperationException();
  }

  @Override
  public String getName() {
    return "dev";
  }

  @Override
  public EnvironmentMode getMode() {
    return EnvironmentMode.LIVE;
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
    throw new UnsupportedOperationException();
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
    throw new UnsupportedOperationException();
  }
}
