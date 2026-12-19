package dev.cloudeko.engine.config.internal;

import io.vertx.core.Future;
import java.util.Map;

/**
 * Reads the files of the config through the Vert.x file system. A file that is not valid fails the future with a
 * {@link ConfigException}, and a file that cannot be read fails it as the file system does.
 */
public interface ConfigReader {

  /**
   * Reads {@code cloudeko.yaml} and checks its labels, targets, environments and variables, and the selectors of its
   * resources.
   */
  Future<Config> read(String file);

  /**
   * Reads the values file of an environment: each variable's value, by its name.
   */
  Future<Map<String, Node>> readValues(String file);
}
