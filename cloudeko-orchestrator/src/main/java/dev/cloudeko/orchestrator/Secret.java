package dev.cloudeko.orchestrator;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;

/**
 * A secret that the project declares. Only {@code cloudeko-kms} can read its value.
 */
@VertxGen
public interface Secret {

  String getName();

  /**
   * Encrypts a value with {@code cloudeko-kms} and stores the ciphertext. It replaces the value that the secret had.
   *
   * @param value the value of the secret
   * @return a future that fails with an {@link IllegalArgumentException} when the project declares no such secret
   */
  Future<Void> set(Buffer value);

  /**
   * Deletes the value of the secret. A plan of a resource that reads the secret fails until the secret has a value
   * again.
   *
   * @return a future that fails with an {@link IllegalArgumentException} when the project declares no such secret
   */
  Future<Void> delete();
}
