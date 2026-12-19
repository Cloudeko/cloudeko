package dev.cloudeko.engine;

import io.vertx.codegen.annotations.Fluent;
import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;

/**
 * Builds one plan of an environment.
 */
@VertxGen
public interface PlanBuilder {

  /**
   * Limits the plan to a resource and what depends on it. Called once per address.
   *
   * @param address such as {@code workloads.frontend}
   */
  @Fluent
  PlanBuilder only(String address);

  /**
   * Replaces a resource even when nothing of it changed, such as to restart a workload. Called once per address.
   */
  @Fluent
  PlanBuilder replace(String address);

  /**
   * @return the changes that bring every resource to the config
   */
  Future<Plan> update();

  /**
   * @return the changes that delete every resource, what depends on a resource first
   */
  Future<Plan> destroy();
}
