package dev.cloudeko.runtime.kms.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.runtime.kms.impl.SecretFile;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SecretFileWriteTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private SecretFile file;

  @BeforeEach
  void createFile(Vertx vertx, ProjectFolder project, ServiceDeployment services) {
    file = new SecretFile(vertx, services.getKeys(), project.getDataFolder().toString());
  }

  private SecretFile createUnreachableFile(Vertx vertx, ProjectFolder project) {
    KeyServiceGrpcClient unreachable = KeyServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress
        .domainSocketAddress(project.getFolder().resolve("none.sock").toString()));
    return new SecretFile(vertx, unreachable, project.getDataFolder().toString());
  }

  private JsonObject readContent(ProjectFolder project) throws IOException {
    return new JsonObject(Files.readString(project.getDataFolder().resolve("secrets.json")));
  }

  @Nested
  class Write {

    @Test
    void keepsOnlyTheCiphertextsOfTheValueAndItsKey(ProjectFolder project) throws TimeoutException, IOException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      String content = Files.readString(project.getDataFolder().resolve("secrets.json"));
      assertThat(content).doesNotContain("hunter2")
          .doesNotContain(Base64.getEncoder().encodeToString("hunter2".getBytes()))
          .doesNotContain(Base64.getUrlEncoder().withoutPadding().encodeToString("hunter2".getBytes()));
      assertThat(new JsonObject(content).fieldNames()).containsExactly("password");
      assertThat(new JsonObject(content).getJsonObject("password").fieldNames()).containsExactlyInAnyOrder("key",
          "value");
    }

    @Test
    void encryptsEachValueUnderAKeyOfItsOwn(ProjectFolder project) throws TimeoutException, IOException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      file.write("token", Buffer.buffer("hunter2")).await(TIMEOUT);

      JsonObject content = readContent(project);
      assertThat(content.getJsonObject("password").getString("key")).isNotEqualTo(content.getJsonObject("token")
          .getString("key"));
      assertThat(content.getJsonObject("password").getString("value")).isNotEqualTo(content.getJsonObject("token")
          .getString("value"));
    }

    @Test
    void encryptsTheSameValueAnewEachTime(ProjectFolder project) throws TimeoutException, IOException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      JsonObject first = readContent(project).getJsonObject("password");

      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(readContent(project).getJsonObject("password").getString("value")).isNotEqualTo(first.getString(
          "value"));
    }

    @Test
    void replacesAValueAndKeepsTheOthers() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      file.write("password", Buffer.buffer("hunter3")).await(TIMEOUT);

      assertThat(file.read("password").await(TIMEOUT).toString()).isEqualTo("hunter3");
      assertThat(file.read("token").await(TIMEOUT).toString()).isEqualTo("abc");
    }

    @Test
    void keepsEveryValueOfWritesAtTheSameTime() throws TimeoutException {
      Future.all(file.write("a", Buffer.buffer("1")), file.write("b", Buffer.buffer("2")), file.write("c", Buffer
          .buffer("3"))).await(TIMEOUT);

      assertThat(file.getNames().await(TIMEOUT)).containsExactly("a", "b", "c");
      assertThat(file.read("b").await(TIMEOUT).toString()).isEqualTo("2");
    }

    @Test
    void writesAgainAfterAWriteFailed(ProjectFolder project) throws TimeoutException, IOException {
      Files.writeString(project.getDataFolder(), "");
      Throwable failure = catchThrowable(() -> file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT));
      Files.delete(project.getDataFolder());

      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      assertThat(failure).isNotNull();
      assertThat(failure.getMessage()).doesNotContain("hunter2");
      assertThat(file.getNames().await(TIMEOUT)).containsExactly("token");
    }

    @Test
    void failsWithoutTheValueAndWritesNothingWhenTheKeyServiceIsUnreachable(Vertx vertx, ProjectFolder project) {
      SecretFile unreachable = createUnreachableFile(vertx, project);

      Throwable failure = catchThrowable(() -> unreachable.write("password", Buffer.buffer("hunter2")).await(TIMEOUT));

      assertThat(failure).isNotNull();
      assertThat(failure.getMessage()).doesNotContain("hunter2");
      assertThat(project.getDataFolder().resolve("secrets.json")).doesNotExist();
    }
  }

  @Nested
  class Delete {

    @Test
    void deletesAValueAndKeepsTheOthers() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      file.delete("password").await(TIMEOUT);

      assertThat(file.read("password").await(TIMEOUT)).isNull();
      assertThat(file.getNames().await(TIMEOUT)).containsExactly("token");
    }

    @Test
    void deletesANameWithoutAValue() throws TimeoutException {
      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      file.delete("password").await(TIMEOUT);

      assertThat(file.getNames().await(TIMEOUT)).containsExactly("token");
    }
  }
}
