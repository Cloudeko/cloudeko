package dev.cloudeko.runtime;

import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;

/**
 * Encrypts and decrypts the digest key, which digests the resource keys in the state. A provider of {@code secrets}
 * implements it.
 */
public interface KeyCipher {

  Future<Buffer> encrypt(Buffer key);

  Future<Buffer> decrypt(Buffer ciphertext);
}
