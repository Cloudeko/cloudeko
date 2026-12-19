package dev.cloudeko.engine.plan.internal;

import dev.cloudeko.engine.config.internal.Node;
import io.vertx.core.Future;
import java.util.Map;

/**
 * Plans the changes of an environment against its state and its providers.
 */
public interface Planner {

  /**
   * Checks the config with the values, reads every resource of the state, and asks each provider for the change of
   * its resources, in the graph's order.
   *
   * @param values the values file of the environment
   */
  Future<PlannedChanges> update(Map<String, Node> values, PlanScope scope);

  /**
   * Plans the deletion of every resource of the state, what depends on a resource first.
   */
  Future<PlannedChanges> destroy(Map<String, Node> values, PlanScope scope);
}
