package dev.cloudeko.orchestrator.state;

import dev.cloudeko.common.JsonFile;
import dev.cloudeko.runtime.KeyCipher;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import java.security.SecureRandom;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

public final class DigestKeyFile {

  private static final int KEY_BYTES = 32;

  private final JsonFile file;
  private final KeyCipher cipher;
  private final SecureRandom random = new SecureRandom();
  private Future<SecretKey> key;

  public DigestKeyFile(Vertx vertx, KeyCipher cipher, String dataFolder) {
    this.file = JsonFile.create(vertx, dataFolder + "/digest-key.json");
    this.cipher = cipher;
  }

  public Future<SecretKey> read(boolean canCreate) {
    if (cipher == null) {
      return Future.failedFuture(new IllegalStateException("The provider of secrets cannot encrypt keys, and the "
          + "state needs an encrypted key to digest its resources' keys."));
    }
    if (key == null || key.failed()) {
      key = file.read().recover(failure -> Future.failedFuture(failure instanceof DecodeException
          ? new IllegalStateException(file.getPath() + " is not JSON: " + failure.getMessage(), failure)
          : failure)).compose(json -> json != null ? decrypt(json) : createMissing(canCreate));
    }
    return key;
  }

  private Future<SecretKey> createMissing(boolean canCreate) {
    return canCreate ? create()
        : Future.failedFuture(new IllegalStateException(file.getPath() + " does not exist, "
            + "and the state has digests made with the key in that file. Restore the file from a backup of the data "
            + "folder."));
  }

  private Future<SecretKey> decrypt(JsonObject json) {
    return cipher.decrypt(Buffer.buffer(json.getBinary("key"))).transform(result -> result.succeeded()
        ? Future.succeededFuture(new SecretKeySpec(result.result().getBytes(), "HmacSHA256"))
        : Future.failedFuture(new IllegalStateException(file.getPath() + " holds no key that cloudeko-kms can "
            + "decrypt: " + result.cause().getMessage(), result.cause())));
  }

  private Future<SecretKey> create() {
    byte[] created = new byte[KEY_BYTES];
    random.nextBytes(created);
    return cipher.encrypt(Buffer.buffer(created))
        .compose(encrypted -> file.write(new JsonObject().put("key", encrypted.getBytes())))
        .map(new SecretKeySpec(created, "HmacSHA256"));
  }
}
