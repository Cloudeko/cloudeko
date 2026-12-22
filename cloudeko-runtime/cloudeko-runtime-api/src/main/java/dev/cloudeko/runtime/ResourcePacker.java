package dev.cloudeko.runtime;

import io.vertx.core.Future;
import java.util.Map;

/**
 * A provider whose resources need files at run time, which go into a bundle. A project file goes to the same path in
 * the bundle, and a download goes to {@code artifacts/sha256/<HEX>/}, so the bundle runs without the project and
 * without the network.
 *
 * @param <K> the specification of a resource
 * @param <A> the status of a resource
 */
@FunctionalInterface
public interface ResourcePacker<K, A> {

  /**
   * Finds the files a resource needs in a bundle. It copies nothing.
   *
   * @return each path in the bundle, with the absolute path of the file or folder that goes there
   */
  Future<Map<String, String>> pack(PackRequest<K, A> request);
}
