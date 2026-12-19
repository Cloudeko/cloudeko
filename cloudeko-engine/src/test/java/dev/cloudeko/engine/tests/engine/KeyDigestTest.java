package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.google.protobuf.ByteString;
import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.impl.EngineImpl;
import dev.cloudeko.kms.api.v1.DecryptRequest;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeoutException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class KeyDigestTest extends EngineTest {

  private Path keyFile() {
    return project.resolve(".cloudeko/digest-key.json");
  }

  private void applyProduction() throws TimeoutException {
    environment("production").plan().update().await(TIMEOUT).apply().await(TIMEOUT);
  }

  private String envDigest() throws IOException {
    return state().getJsonObject("resources").getJsonObject("workloads.weather").getJsonObject("keys").getString(
        "env");
  }

  private byte[] decryptKey() throws IOException, TimeoutException {
    KeyServiceGrpcClient keys = KeyServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress
        .domainSocketAddress(services.resolve("kms.sock").toString()));
    byte[] ciphertext = new JsonObject(Files.readString(keyFile())).getBinary("key");
    return keys.decrypt(DecryptRequest.newBuilder().setCiphertext(ByteString.copyFrom(ciphertext)).build()).await(
        TIMEOUT).getPlaintext().toByteArray();
  }

  @Test
  void digestsEachKeyWithAnHmacUnderTheKeyOfTheDataFolder() throws TimeoutException, IOException,
      GeneralSecurityException {
    applyProduction();

    byte[] env = providers.get("workloads").getKeys("workloads.weather").getJsonObject("env").encode().getBytes(
        StandardCharsets.UTF_8);
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(decryptKey(), "HmacSHA256"));
    assertThat(envDigest()).isEqualTo("hmac-sha256:" + HexFormat.of().formatHex(mac.doFinal(env)));
    assertThat(envDigest()).isNotEqualTo("sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
        .digest(env)));
  }

  @Test
  void digestsTheSameSecretDifferentlyInAnotherDataFolder() throws TimeoutException, IOException {
    applyProduction();
    String first = envDigest();
    Files.delete(project.resolve(".cloudeko/state.json"));
    Files.delete(keyFile());

    applyProduction();

    assertThat(envDigest()).startsWith("hmac-sha256:").isNotEqualTo(first);
  }

  @Test
  void keepsTheDigestsAcrossEngines() throws TimeoutException, IOException {
    applyProduction();
    String first = envDigest();

    assertThat(environment("production").plan().update().await(TIMEOUT).getChanges()).isEmpty();
    applyProduction();
    assertThat(envDigest()).isEqualTo(first);
  }

  @Test
  void createsTheKeyOnTheFirstPlanOnly() throws TimeoutException, IOException {
    assertThat(keyFile()).doesNotExist();

    environment("dev").plan().update().await(TIMEOUT);
    String created = Files.readString(keyFile());
    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(keyFile()).hasContent(created);
    assertThat(project.resolve(".cloudeko/digest-key.json.tmp")).doesNotExist();
  }

  @Test
  void keepsOnlyTheCiphertextOfTheKey() throws TimeoutException, IOException {
    applyProduction();

    byte[] key = decryptKey();
    JsonObject content = new JsonObject(Files.readString(keyFile()));
    assertThat(key).hasSize(32);
    assertThat(content.fieldNames()).containsExactly("key");
    assertThat(content.getBinary("key")).isNotEqualTo(key);
    assertThat(Files.readString(keyFile())).doesNotContain(Base64.getEncoder().encodeToString(key)).doesNotContain(
        HexFormat.of().formatHex(key));
  }

  @Test
  void failsWhenTheKeyFileIsGoneAndTheStateHasDigests() throws TimeoutException, IOException {
    applyProduction();
    Files.delete(keyFile());

    Throwable failure = catchThrowable(() -> environment("production").plan().update().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(keyFile() + " does not exist, and the "
        + "state holds digests made with the key it held. Restore it from a copy of the data folder.");
    assertThat(keyFile()).doesNotExist();
  }

  @Test
  void failsWhenTheKeyCannotBeDecryptedAndNeverShowsTheKey() throws TimeoutException, IOException {
    applyProduction();
    byte[] key = decryptKey();
    Files.writeString(keyFile(), new JsonObject().put("key", "not a ciphertext".getBytes()).encode());

    Throwable failure = catchThrowable(() -> environment("production").plan().update().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(keyFile()
        + " holds no key that cloudeko-kms can decrypt: ");
    assertThat(failure.getMessage()).doesNotContain(Base64.getEncoder().encodeToString(key)).doesNotContain(HexFormat
        .of().formatHex(key));
  }

  @Test
  void failsWhenTheKeyFileIsNotJson() throws TimeoutException, IOException {
    applyProduction();
    Files.writeString(keyFile(), "{");

    assertThat(catchThrowable(() -> environment("production").plan().update().await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessageStartingWith(
            keyFile() + " holds no key that cloudeko-kms can "
                + "decrypt: ");
  }

  @Test
  void triesTheKeyAgainAfterAFailure() throws TimeoutException, IOException {
    applyProduction();
    String content = Files.readString(keyFile());
    Files.writeString(keyFile(), "{");
    Engine engine = new EngineImpl(options(), (vertx, clients, application, environment) -> List.copyOf(providers
        .values()));
    vertx.deployVerticle(engine).await(TIMEOUT);
    assertThat(catchThrowable(() -> engine.getApplication().environment("production").plan().update().await(
        TIMEOUT))).isNotNull();

    Files.writeString(keyFile(), content);

    assertThat(engine.getApplication().environment("production").plan().update().await(TIMEOUT).getChanges())
        .isEmpty();
  }
}
