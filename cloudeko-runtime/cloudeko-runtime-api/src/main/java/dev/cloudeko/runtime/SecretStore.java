package dev.cloudeko.runtime;

import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import java.util.List;

/**
 * The store of secret values. A provider of {@code secrets} implements it.
 */
public interface SecretStore {

  /**
   * @return the names of the secrets that have a value, sorted
   */
  Future<List<String>> getNames();

  Future<Void> write(String name, Buffer value);

  Future<Void> delete(String name);
}
