package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.impl.SecretFile;
import dev.cloudeko.engine.provider.impl.SecretsProvider;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SecretsProviderTest extends ServiceTest {

  private SecretFile file;
  private SecretsProvider provider;

  @BeforeEach
  void createProvider() {
    file = new SecretFile(vertx.fileSystem(), keys, data.toString());
    provider = new SecretsProvider(file);
  }

  @Test
  void keepsOnlyCiphertextsInTheFile() throws TimeoutException, IOException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

    String content = Files.readString(data.resolve("secrets.json"));
    assertThat(content).doesNotContain("hunter2").doesNotContain(Base64.getEncoder().encodeToString("hunter2"
        .getBytes()));
    assertThat(new JsonObject(content).getJsonObject("password").fieldNames()).containsExactlyInAnyOrder("key",
        "value");
  }

  @Test
  void readsTheValueItWrote() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

    assertThat(file.read("password").await(TIMEOUT).toString()).isEqualTo("hunter2");
    assertThat(file.read("token").await(TIMEOUT)).isNull();
  }

  @Test
  void replacesAValueAndKeepsTheOthers() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
    file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

    file.write("password", Buffer.buffer("hunter3")).await(TIMEOUT);

    assertThat(file.read("password").await(TIMEOUT).toString()).isEqualTo("hunter3");
    assertThat(file.getNames().await(TIMEOUT)).containsExactly("password", "token");
  }

  @Test
  void writesValuesOneAfterTheOther() throws TimeoutException {
    Future.all(file.write("a", Buffer.buffer("1")), file.write("b", Buffer.buffer("2")), file.write("c",
        Buffer.buffer("3"))).await(TIMEOUT);

    assertThat(file.getNames().await(TIMEOUT)).containsExactly("a", "b", "c");
  }

  @Test
  void hasNoNamesWithoutAFile() throws TimeoutException {
    assertThat(file.getNames().await(TIMEOUT)).isEmpty();
  }

  @Test
  void failsOnAValueMovedToAnotherName() throws TimeoutException, IOException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
    JsonObject content = new JsonObject(Files.readString(data.resolve("secrets.json")));
    Files.writeString(data.resolve("secrets.json"), new JsonObject().put("token", content.getJsonObject("password"))
        .encode());

    Throwable failure = catchThrowable(() -> file.read("token").await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(data.resolve("secrets.json")
        + " holds a value of the secret token that cannot be decrypted: ");
    assertThat(failure.getMessage()).doesNotContain("hunter2");
  }

  @Test
  void deletesAValue() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

    provider.delete("secrets.password", new JsonObject()).await(TIMEOUT);

    assertThat(file.read("password").await(TIMEOUT)).isNull();
    assertThat(file.getNames().await(TIMEOUT)).isEmpty();
  }

  @Test
  void plansTheValueOfASecret() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

    PlannedChange change = provider.plan("secrets.password", null, new JsonObject(), Set.of()).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes()).isEqualTo(new JsonObject().put("value", "hunter2"));
  }

  @Test
  void plansNoChangeOfASecretWhoseKeysAreTheSame() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter3")).await(TIMEOUT);

    PlannedChange change = provider.plan("secrets.password", new JsonObject().put("value", "hunter2"),
        new JsonObject(), Set.of()).await(TIMEOUT);

    assertThat(change.action()).isNull();
    assertThat(change.attributes().getString("value")).isEqualTo("hunter3");
  }

  @Test
  void plansAnUpdateOfItsDescription() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

    PlannedChange change = provider.plan("secrets.password", new JsonObject().put("value", "hunter2"),
        new JsonObject().put("description", "new"), Set.of("description")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
  }

  @Test
  void failsToPlanASecretWithoutAValueNamingItAndTheCommand() {
    Throwable failure = catchThrowable(() -> provider.plan("secrets.password", null, new JsonObject(), Set.of())
        .await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(
        "secrets.password has no value. Set one with cloudeko secret set password.");
  }

  @Test
  void appliesAndReadsTheValue() throws TimeoutException {
    file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

    assertThat(provider.apply("secrets.password", null, new JsonObject()).await(TIMEOUT).getString("value"))
        .isEqualTo("hunter2");
    assertThat(provider.read("secrets.password", new JsonObject()).await(TIMEOUT).getString("value")).isEqualTo(
        "hunter2");
  }

  @Test
  void readsNothingOfASecretWithoutAValue() throws TimeoutException {
    assertThat(provider.read("secrets.password", new JsonObject()).await(TIMEOUT)).isNull();
  }

  @Test
  void failsWhenTheKeyServiceDoesNotAnswer() {
    SecretFile elsewhere = new SecretFile(vertx.fileSystem(), KeyServiceGrpcClient.create(GrpcClient.client(vertx),
        SocketAddress.domainSocketAddress(folder.resolve("none.sock").toString())), data.toString());

    assertThat(catchThrowable(() -> elsewhere.write("password", Buffer.buffer("hunter2")).await(TIMEOUT))).isNotNull()
        .satisfies(failure -> assertThat(failure.getMessage()).doesNotContain("hunter2"));
  }
}
