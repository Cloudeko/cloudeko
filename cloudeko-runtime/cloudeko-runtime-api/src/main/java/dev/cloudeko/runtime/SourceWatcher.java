package dev.cloudeko.runtime;

import io.vertx.core.Future;

/**
 * A provider whose resources are made from files of the project, which a live environment watches. When the
 * fingerprint of a resource changes, the environment plans and applies that resource and what depends on it.
 *
 * @param <K> the specification of a resource
 */
@FunctionalInterface
public interface SourceWatcher<K> {

  /**
   * Reads the size and modification time of each file that a resource is made from, without their content.
   *
   * @return a text that changes when one of the files is added, removed or written, or {@code null} for a resource
   * made from no files
   */
  Future<String> fingerprint(K specification);
}
