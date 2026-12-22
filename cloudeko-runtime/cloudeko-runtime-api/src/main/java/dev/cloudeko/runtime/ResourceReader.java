package dev.cloudeko.runtime;

import io.vertx.core.Future;

/**
 * Reads the current status of a resource.
 *
 * @param <A> the status of a resource
 */
@FunctionalInterface
public interface ResourceReader<A> {

  Future<ReadResponse<A>> read(ReadRequest<A> request);
}
