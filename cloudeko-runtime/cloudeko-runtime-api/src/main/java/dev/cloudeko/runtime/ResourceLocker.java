package dev.cloudeko.runtime;

import dev.cloudeko.model.ArtifactLock;
import io.vertx.core.Future;

/**
 * A provider whose resources download URLs, with the SHA-256 digest of each URL kept in {@code cloudeko.lock}.
 *
 * @param <K> the specification of a resource
 */
@FunctionalInterface
public interface ResourceLocker<K> {

  /**
   * Downloads each URL of a resource once.
   *
   * @return a future that completes with the SHA-256 digest of each URL it downloads, and with none for a resource
   * that downloads nothing, such as a project path
   */
  Future<ArtifactLock> lock(LockRequest<K> request);
}
