package dev.cloudeko.publishing.tests;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.Plan;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.List;

final class TestPlanBuilder implements PlanBuilder {

  private final List<ResourceAddress> needed;

  TestPlanBuilder(List<ResourceAddress> needed) {
    this.needed = needed;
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
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder rollback(String name) {
    throw new UnsupportedOperationException();
  }

  @Override
  public PlanBuilder needed(List<ResourceAddress> addresses) {
    needed.addAll(addresses);
    return this;
  }

  @Override
  public PlanBuilder progressHandler(Handler<Progress> handler) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Plan> update() {
    return Future.succeededFuture(new Plan().setEnvironment("production"));
  }

  @Override
  public Future<Plan> destroy() {
    throw new UnsupportedOperationException();
  }
}
