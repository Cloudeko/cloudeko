package dev.cloudeko.engine.provider.impl;

import com.google.protobuf.ByteString;
import dev.cloudeko.kms.api.v1.DecryptRequest;
import dev.cloudeko.kms.api.v1.EncryptRequest;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.CopyOptions;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The values of the secrets, in {@code secrets.json} of the data folder. Each value is encrypted with AES-256-GCM
 * under a data key of its own, bound to the secret's name, and {@code cloudeko-kms} encrypts the data key. The file
 * holds only the two ciphertexts.
 */
public final class SecretFile {

  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final FileSystem fileSystem;
  private final KeyServiceGrpcClient keys;
  private final String folder;
  private final String file;
  private final SecureRandom random = new SecureRandom();
  private Future<Void> writing = Future.succeededFuture();

  public SecretFile(FileSystem fileSystem, KeyServiceGrpcClient keys, String dataFolder) {
    this.fileSystem = fileSystem;
    this.keys = keys;
    this.folder = dataFolder;
    this.file = dataFolder + "/secrets.json";
  }

  /**
   * @return the names of the secrets that have a value, sorted
   */
  public Future<List<String>> getNames() {
    return fileSystem.exists(file).compose(exists -> exists ? fileSystem.readFile(file)
        : Future.succeededFuture(Buffer
            .buffer("{}")))
        .map(content -> new JsonObject(content).fieldNames().stream().sorted().toList());
  }

  /**
   * @return the value of a secret, or {@code null} when it has none
   */
  public Future<Buffer> read(String name) {
    return fileSystem.exists(file).compose(exists -> exists ? fileSystem.readFile(file)
        : Future.succeededFuture(Buffer
            .buffer("{}")))
        .map(JsonObject::new).compose(all -> all.containsKey(name) ? decrypt(name, all
            .getJsonObject(name)) : Future.succeededFuture());
  }

  public Future<Void> write(String name, Buffer value) {
    return encrypt(name, value).compose(entry -> change(all -> all.put(name, entry)));
  }

  public Future<Void> delete(String name) {
    return change(all -> all.remove(name));
  }

  /**
   * Changes the file after every earlier change, and writes it whole into a temporary file that it renames.
   */
  private Future<Void> change(Consumer<JsonObject> change) {
    String temporary = file + ".tmp";
    writing = writing.otherwiseEmpty().compose(_ -> fileSystem.mkdirs(folder)).compose(_ -> fileSystem.exists(file)).compose(
        exists -> exists ? fileSystem.readFile(file) : Future.succeededFuture(Buffer.buffer("{}"))).compose(content -> {
          JsonObject all = new JsonObject(content);
          change.accept(all);
          return fileSystem.writeFile(temporary, all.toBuffer());
        }).compose(_ -> fileSystem.move(temporary, file, new CopyOptions().setAtomicMove(true).setReplaceExisting(true)));
    return writing;
  }

  private Future<JsonObject> encrypt(String name, Buffer value) {
    byte[] dataKey;
    byte[] sealed;
    try {
      KeyGenerator generator = KeyGenerator.getInstance("AES");
      generator.init(256, random);
      dataKey = generator.generateKey().getEncoded();
      byte[] nonce = new byte[NONCE_BYTES];
      random.nextBytes(nonce);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(dataKey, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
      sealed = Buffer.buffer(nonce).appendBytes(cipher.doFinal(value.getBytes())).getBytes();
    } catch (GeneralSecurityException e) {
      return Future.failedFuture(new IllegalStateException("The value of the secret " + name
          + " cannot be encrypted: " + e.getMessage(), e));
    }
    return keys.encrypt(EncryptRequest.newBuilder().setPlaintext(ByteString.copyFrom(dataKey)).build()).map(
        encrypted -> new JsonObject().put("key", encrypted.getCiphertext().toByteArray()).put("value", sealed));
  }

  private Future<Buffer> decrypt(String name, JsonObject entry) {
    return keys.decrypt(DecryptRequest.newBuilder().setCiphertext(ByteString.copyFrom(entry.getBinary("key")))
        .build()).compose(decrypted -> {
          byte[] sealed = entry.getBinary("value");
          try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(decrypted.getPlaintext().toByteArray(), "AES"),
                new GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES));
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            return Future.succeededFuture(Buffer.buffer(cipher.doFinal(Arrays.copyOfRange(sealed, NONCE_BYTES,
                sealed.length))));
          } catch (GeneralSecurityException e) {
            return Future.failedFuture(new IllegalStateException(file + " holds a value of the secret " + name
                + " that cannot be decrypted: " + e.getMessage(), e));
          }
        });
  }
}
