package dev.cloudeko.runtime.kms.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.runtime.KeyCipher;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.SecretStore;
import dev.cloudeko.runtime.kms.impl.SecretFile;
import dev.cloudeko.runtime.kms.impl.SecretsProvider;
import dev.cloudeko.runtime.kms.impl.SecretsProviderFactory;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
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
class SecretStoreTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private SecretFile file;
  private SecretsProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) {
    file = new SecretFile(vertx, services.getKeys(), project.getDataFolder().toString());
    provider = new SecretsProvider(file, services.getKeys());
  }

  @Nested
  class Values {

    @Test
    void writesAValueThatTheFileReads(ProjectFolder project) throws TimeoutException, IOException {
      SecretStore store = provider;

      store.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(file.read("password").await(TIMEOUT).toString()).isEqualTo("hunter2");
      assertThat(Files.readString(project.getDataFolder().resolve("secrets.json"))).doesNotContain("hunter2");
    }

    @Test
    void listsTheNamesSorted() throws TimeoutException {
      SecretStore store = provider;
      store.write("token", Buffer.buffer("abc")).await(TIMEOUT);
      store.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(store.getNames().await(TIMEOUT)).containsExactly("password", "token");
    }

    @Test
    void deletesAValueAndKeepsTheOthers() throws TimeoutException {
      SecretStore store = provider;
      store.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);
      store.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      store.delete("password").await(TIMEOUT);

      assertThat(store.getNames().await(TIMEOUT)).containsExactly("token");
      assertThat(file.read("password").await(TIMEOUT)).isNull();
    }
  }

  @Nested
  class Environments {

    private SecretsProvider create(Vertx vertx, ProjectFolder project, ServiceDeployment services,
        String environment) {
      return new SecretsProviderFactory().create(vertx, new ProviderOptions().setKmsSocket(services.getKmsSocket())
          .setDataFolder(project.getDataFolder().toString()).setEnvironmentFolder(project.getDataFolder()
              + "/environments/" + environment));
    }

    @Test
    void keepsTheSecretsOfEachEnvironmentInItsFolder(Vertx vertx, ProjectFolder project, ServiceDeployment services)
        throws TimeoutException {
      SecretStore dev = create(vertx, project, services, "dev");

      dev.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      assertThat(project.getDataFolder().resolve("environments/dev/secrets.json")).exists();
      assertThat(project.getDataFolder().resolve("secrets.json")).doesNotExist();
    }

    @Test
    void listsOnlyTheSecretsOfItsEnvironment(Vertx vertx, ProjectFolder project, ServiceDeployment services)
        throws TimeoutException {
      SecretStore dev = create(vertx, project, services, "dev");
      SecretStore production = create(vertx, project, services, "production");
      production.write("password", Buffer.buffer("hunter2")).await(TIMEOUT);

      dev.write("token", Buffer.buffer("abc")).await(TIMEOUT);

      assertThat(dev.getNames().await(TIMEOUT)).containsExactly("token");
      assertThat(production.getNames().await(TIMEOUT)).containsExactly("password");
    }

    @Test
    void deletesOnlyTheSecretOfItsEnvironment(Vertx vertx, ProjectFolder project, ServiceDeployment services)
        throws TimeoutException {
      SecretStore dev = create(vertx, project, services, "dev");
      SecretStore production = create(vertx, project, services, "production");
      dev.write("password", Buffer.buffer("one")).await(TIMEOUT);
      production.write("password", Buffer.buffer("two")).await(TIMEOUT);

      dev.delete("password").await(TIMEOUT);

      assertThat(dev.getNames().await(TIMEOUT)).isEmpty();
      assertThat(production.getNames().await(TIMEOUT)).containsExactly("password");
    }
  }

  @Nested
  class DigestKey {

    @Test
    void decryptsTheKeyItEncrypted() throws TimeoutException {
      KeyCipher cipher = provider;

      Buffer ciphertext = cipher.encrypt(Buffer.buffer("a digest key")).await(TIMEOUT);

      assertThat(ciphertext.toString()).doesNotContain("a digest key");
      assertThat(cipher.decrypt(ciphertext).await(TIMEOUT).toString()).isEqualTo("a digest key");
    }

    @Test
    void encryptsTheSameKeyAnewEachTime() throws TimeoutException {
      KeyCipher cipher = provider;

      Buffer first = cipher.encrypt(Buffer.buffer("a digest key")).await(TIMEOUT);
      Buffer second = cipher.encrypt(Buffer.buffer("a digest key")).await(TIMEOUT);

      assertThat(first).isNotEqualTo(second);
    }

    @Test
    void failsToDecryptWhatItDidNotEncrypt() {
      KeyCipher cipher = provider;

      assertThat(catchThrowable(() -> cipher.decrypt(Buffer.buffer("not a ciphertext")).await(TIMEOUT))).isNotNull();
    }
  }
}
