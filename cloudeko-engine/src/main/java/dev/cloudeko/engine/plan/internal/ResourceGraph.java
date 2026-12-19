package dev.cloudeko.engine.plan.internal;

import java.util.List;
import java.util.Set;

/**
 * The resources of a target, each after the resources its keys refer to or wait for.
 */
public interface ResourceGraph {

  /**
   * @return every resource, the ones it depends on first
   */
  List<String> getOrder();

  Set<String> getDependencies(String address);

  Set<String> getDependents(String address);

  /**
   * @return the resources and every resource that depends on them, in the graph's order
   */
  Set<String> reach(Set<String> addresses);
}
