package dev.cloudeko.runtime;

import io.vertx.core.Future;

/**
 * Plans what changes for a resource, without changing anything.
 *
 * @param <K> the specification of a resource
 * @param <A> the status of a resource
 */
@FunctionalInterface
public interface ResourcePlanner<K, A> {

  Future<PlanResponse<A>> plan(PlanRequest<K, A> request);
}
