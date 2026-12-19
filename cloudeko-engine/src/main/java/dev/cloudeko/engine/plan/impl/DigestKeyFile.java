package dev.cloudeko.engine.plan.impl;

import com.google.protobuf.ByteString;
import dev.cloudeko.kms.api.v1.DecryptRequest;
import dev.cloudeko.kms.api.v1.EncryptRequest;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import io.vertx.core.Future;
import io.vertx.core.file.CopyOptions;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.security.SecureRandom;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * The key that digests the keys of the resources in the state, in {@code digest-key.json} of the data folder. The
 * file holds only its ciphertext from {@code cloudeko-kms}.
 */
public final class DigestKeyFile {

  private static final int KEY_BYTES = 32;

  private final FileSystem fileSystem;
  private final KeyServiceGrpcClient keys;
  private final String folder;
  private final String file;
  private final SecureRandom random = new SecureRandom();
  private Future<SecretKey> key;

  public DigestKeyFile(FileSystem fileSystem, KeyServiceGrpcClient keys, String dataFolder) {
    this.fileSystem = fileSystem;
    this.keys = keys;
    this.folder = dataFolder;
    this.file = dataFolder + "/digest-key.json";
  }

  /**
   * Reads the key, and creates it when the file does not exist and {@code canCreate} is set. A failed read is tried
   * again on the next call.
   *
   * @param canCreate whether nothing was digested yet, so that a missing file can be created
   */
  Future<SecretKey> read(boolean canCreate) {
    if (key == null || key.failed()) {
      key = fileSystem.exists(file).compose(exists -> {
        if (exists) {
          return decrypt();
        }
        if (canCreate) {
          return create();
        }
        return Future.failedFuture(new IllegalStateException(file + " does not exist, and the state holds digests "
            + "made with the key it held. Restore it from a copy of the data folder."));
      });
    }
    return key;
  }

  private Future<SecretKey> decrypt() {
    return fileSystem.readFile(file).compose(content -> keys.decrypt(DecryptRequest.newBuilder().setCiphertext(
        ByteString.copyFrom(new JsonObject(content).getBinary("key"))).build())).transform(result -> result
            .succeeded()
                ? Future.succeededFuture(new SecretKeySpec(result.result().getPlaintext().toByteArray(),
                    "HmacSHA256"))
                : Future.failedFuture(new IllegalStateException(file
                    + " holds no key that cloudeko-kms can decrypt: " + result.cause().getMessage(),
                    result
                        .cause())));
  }

  /**
   * Creates a random key, and writes its ciphertext into a temporary file that it renames.
   */
  private Future<SecretKey> create() {
    byte[] created = new byte[KEY_BYTES];
    random.nextBytes(created);
    String temporary = file + ".tmp";
    return fileSystem.mkdirs(folder).compose(_ -> keys.encrypt(EncryptRequest.newBuilder().setPlaintext(ByteString
        .copyFrom(created)).build())).compose(encrypted -> fileSystem.writeFile(temporary,
            new JsonObject().put("key", encrypted.getCiphertext().toByteArray()).toBuffer()))
        .compose(
            _ -> fileSystem.move(temporary, file, new CopyOptions().setAtomicMove(true)))
        .map(
            new SecretKeySpec(created, "HmacSHA256"));
  }
}
