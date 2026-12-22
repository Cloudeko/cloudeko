package dev.cloudeko.server.tests;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.Plan;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.List;

final class TestPlanBuilder implements PlanBuilder {

  private final TestEnvironment environment;

  TestPlanBuilder(TestEnvironment environment) {
    this.environment = environment;
  }

  @Override
  public PlanBuilder only(ResourceAddress address) {
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder replace(ResourceAddress address) {
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder install(String name, String version) {
    environment.install(name, version);
    return this;
  }

  @Override
  public PlanBuilder rollback(String name) {
    environment.rollback(name);
    return this;
  }

  @Override
  public PlanBuilder needed(List<ResourceAddress> addresses) {
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder progressHandler(Handler<Progress> handler) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Plan> update() {
    return environment.update();
  }

  @Override
  public Future<Plan> destroy() {
    throw new UnsupportedOperationException();
  }
}
