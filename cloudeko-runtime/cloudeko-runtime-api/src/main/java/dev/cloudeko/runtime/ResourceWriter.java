package dev.cloudeko.runtime;

import io.vertx.core.Future;

/**
 * Creates, changes and deletes resources.
 *
 * @param <K> the specification of a resource
 * @param <A> the status of a resource
 */
public interface ResourceWriter<K, A> {

  /**
   * Creates a resource, or brings it to its specification.
   */
  Future<ApplyResponse<A>> apply(ApplyRequest<K, A> request);

  Future<Void> delete(DeleteRequest<A> request);
}
