package dev.cloudeko.engine.plan.internal;

import dev.cloudeko.engine.ApplyResult;
import io.vertx.core.Future;

/**
 * Applies a plan under the state's lock, and writes the state after each resource.
 */
public interface Applier {

  /**
   * Applies the deletions first, then the other changes in the graph's order, each as soon as what it depends on is
   * applied. It evaluates the keys of each resource just before it.
   *
   * @return the changes it made, in the order of the plan, and the serial of the state it wrote. A change that was
   * planned again with its keys known, and that left nothing to change, is not among them. It fails when the state
   * changed since the plan, when another apply holds the lock, or with an {@link ApplyException} naming the first
   * resource that failed
   */
  Future<ApplyResult> apply(PlannedChanges changes);
}
