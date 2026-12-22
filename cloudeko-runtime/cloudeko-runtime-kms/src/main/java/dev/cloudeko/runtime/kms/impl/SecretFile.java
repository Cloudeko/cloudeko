package dev.cloudeko.runtime.kms.impl;

import com.google.protobuf.ByteString;
import dev.cloudeko.common.JsonFile;
import dev.cloudeko.kms.api.v1.DecryptRequest;
import dev.cloudeko.kms.api.v1.EncryptRequest;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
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

public final class SecretFile {

  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final KeyServiceGrpcClient keys;
  private final JsonFile file;
  private final SecureRandom random = new SecureRandom();
  private Future<Void> writing = Future.succeededFuture();

  public SecretFile(Vertx vertx, KeyServiceGrpcClient keys, String folder) {
    this.keys = keys;
    this.file = JsonFile.create(vertx, folder + "/secrets.json");
  }

  public Future<List<String>> getNames() {
    return readAll().map(all -> all.fieldNames().stream().sorted().toList());
  }

  public Future<Buffer> read(String name) {
    return readAll().compose(all -> all.containsKey(name) ? decrypt(name, all.getJsonObject(name))
        : Future.succeededFuture());
  }

  public Future<Void> write(String name, Buffer value) {
    return encrypt(name, value).compose(entry -> change(all -> all.put(name, entry)));
  }

  public Future<Void> delete(String name) {
    return change(all -> all.remove(name));
  }

  private Future<Void> change(Consumer<JsonObject> change) {
    writing = writing.otherwiseEmpty().compose(_ -> readAll()).compose(all -> {
      change.accept(all);
      return file.write(all);
    });
    return writing;
  }

  private Future<JsonObject> readAll() {
    return file.read().map(all -> all == null ? new JsonObject() : all);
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
            return Future.failedFuture(new IllegalStateException(file.getPath() + " holds a value of the secret " + name
                + " that cannot be decrypted: " + e.getMessage(), e));
          }
        });
  }
}
