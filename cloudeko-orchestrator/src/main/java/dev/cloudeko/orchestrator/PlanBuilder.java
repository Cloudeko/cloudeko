package dev.cloudeko.orchestrator;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Plan;
import io.vertx.codegen.annotations.Fluent;
import io.vertx.codegen.annotations.GenIgnore;
import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.List;

/**
 * A builder for one plan of an environment.
 */
@VertxGen
public interface PlanBuilder {

  /**
   * Limits the plan to a resource and the resources that depend on it. Call it once for each address.
   *
   * @param address the address of the resource, such as {@code workloads.frontend}
   * @return this builder
   */
  @Fluent
  PlanBuilder only(ResourceAddress address);

  /**
   * Replaces a resource even when it has no change, such as to restart a workload. Call it once for each address.
   *
   * @param address the address of the resource, such as {@code workloads.frontend}
   * @return this builder
   */
  @Fluent
  PlanBuilder replace(ResourceAddress address);

  /**
   * Installs a version of a package from the update feed. The plan sets the package's version variable to this
   * version, and adds the SHA-256 digest that the feed lists for this machine's target to the project's
   * {@code ArtifactLock}. {@link #update()} fails when the feed lists no such version for the target.
   *
   * @param name the name of a package in {@code updates}
   * @param version the version to install
   * @return this builder
   */
  @Fluent
  PlanBuilder install(String name, String version);

  /**
   * Installs the version of a package that the environment installed before the current one. {@link #update()} fails
   * when the state has no earlier version.
   *
   * @param name the name of a package in {@code updates}
   * @return this builder
   */
  @Fluent
  PlanBuilder rollback(String name);

  /**
   * Limits the plan to some resources and the resources that they read. An empty list limits the plan to no
   * resource.
   *
   * @param addresses the addresses of the resources
   * @return this builder
   */
  @Fluent
  PlanBuilder needed(List<ResourceAddress> addresses);

  /**
   * Adds a handler that receives the {@link Progress} of this plan only. It receives each event before the handlers
   * of the environment.
   *
   * @param handler the handler
   * @return this builder
   */
  @Fluent
  @GenIgnore(GenIgnore.PERMITTED_TYPE)
  PlanBuilder progressHandler(Handler<Progress> handler);

  /**
   * Plans the changes that bring every resource to the state that the project declares.
   *
   * @return the plan
   */
  Future<Plan> update();

  /**
   * Plans the changes that delete every resource. A resource is deleted after the resources that depend on it. The
   * plan fails with an {@link IllegalStateException} when the builder replaces a resource, installs a package, or
   * has {@link #needed(List)}.
   *
   * @return the plan, or a failure as described above
   */
  Future<Plan> destroy();
}
