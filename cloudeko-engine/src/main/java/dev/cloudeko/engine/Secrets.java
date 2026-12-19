package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import java.util.List;

@VertxGen
public interface Secrets {

  /**
   * @return the names of the secrets that have a value, never the values
   */
  Future<List<String>> list();

  /**
   * Encrypts a value with {@code cloudeko-kms} and keeps the ciphertext.
   *
   * @throws IllegalArgumentException when the config declares no secret of that name
   */
  Future<Void> set(String name, Buffer value);

  /**
   * Deletes a secret's value. A plan of a resource that needs it fails until it is set again.
   *
   * @throws IllegalArgumentException when the config declares no secret of that name
   */
  Future<Void> delete(String name);
}
