package dev.cloudeko.runtime.kms.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.runtime.kms.impl.SecretFile;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SecretFileReadTest {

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
  class Read {

    @Test
    void readsTheValueItWrote() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(file.read("password").await(TIMEOUT).toString()).isEqualTo("hunter2");
    }

    @Test
    void readsEveryByteOfAValue() throws TimeoutException {
      byte[] bytes = new byte[256];
      for (int i = 0; i < bytes.length; i++) {
        bytes[i] = (byte) i;
      }
      file.write("key", Buffer.buffer(bytes)).await(TIMEOUT);

      assertThat(file.read("key").await(TIMEOUT).getBytes()).isEqualTo(bytes);
    }

    @Test
    void readsAnEmptyValue() throws TimeoutException {
      file.write("password", Buffer.buffer()).await(TIMEOUT);

      assertThat(file.read("password").await(TIMEOUT).length()).isZero();
    }

    @Test
    void readsNothingOfANameWithoutAValue() throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(file.read("token").await(TIMEOUT)).isNull();
    }

    @Test
    void readsNothingWithoutAFile() throws TimeoutException {
      assertThat(file.read("password").await(TIMEOUT)).isNull();
    }

    @Test
    void failsWithoutTheValueOnAValueMovedToAnotherName(ProjectFolder project) throws TimeoutException, IOException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      JsonObject content = readContent(project);
      Files.writeString(project.getDataFolder().resolve("secrets.json"), new JsonObject().put("token", content
          .getJsonObject("password")).encode());

      Throwable failure = catchThrowable(() -> file.read("token").await(TIMEOUT));

      assertThat(failure).isInstanceOf(IllegalStateException.class)
          .hasMessageStartingWith(project.getDataFolder().resolve("secrets.json")
              + " holds a value of the secret token that cannot be decrypted: ")
          .hasMessageNotContaining("hunter2");
    }

    @Test
    void failsWithoutTheValueWhenTheKeyServiceIsUnreachable(Vertx vertx, ProjectFolder project)
        throws TimeoutException {
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      Throwable failure = catchThrowable(() -> createUnreachableFile(vertx, project).read("password").await(TIMEOUT));

      assertThat(failure).isNotNull();
      assertThat(failure.getMessage()).doesNotContain("hunter2");
    }
  }

  @Nested
  class Names {

    @Test
    void hasNoNamesWithoutAFile() throws TimeoutException {
      assertThat(file.getNames().await(TIMEOUT)).isEmpty();
    }

    @Test
    void sortsTheNames() throws TimeoutException {
      file.write("token", Buffer.buffer("abc")).await(TIMEOUT);
      file.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(file.getNames().await(TIMEOUT)).containsExactly("password", "token");
    }
  }
}
