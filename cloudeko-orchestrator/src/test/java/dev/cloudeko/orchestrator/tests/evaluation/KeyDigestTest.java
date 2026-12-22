package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Orchestrator;
import dev.cloudeko.orchestrator.impl.OrchestratorImpl;
import dev.cloudeko.orchestrator.tests.OrchestratorDeployer;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.TimeoutException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class KeyDigestTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  private Path keyFile(ProjectFolder project, String environment) {
    return project.getDataFolder().resolve("environments/" + environment + "/digest-key.json");
  }

  private void applyProduction(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    apply(orchestrators.deploy(project, fakes).environment("production")).await(TIMEOUT);
  }

  private String environmentKeyDigest(ProjectFolder project) throws IOException {
    return project.state("production").getJsonObject("resources").getJsonObject("workloads.weather").getJsonObject("keys")
        .getString(
            "env");
  }

  private byte[] decryptKey(ProjectFolder project) throws IOException, TimeoutException {
    byte[] ciphertext = new JsonObject(Files.readString(keyFile(project, "production"))).getBinary("key");
    return fakeSecrets.decrypt(Buffer.buffer(ciphertext)).await(TIMEOUT).getBytes();
  }

  @Test
  void digestsEachKeyWithAnHmacUnderTheKeyOfTheDataFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException,
      GeneralSecurityException {
    applyProduction(project, orchestrators);

    byte[] environmentVariables = new JsonObject(new TreeMap<>(fakeWorkloads.getKeys("workloads.weather").getJsonObject("env")
        .getMap())).encode().getBytes(StandardCharsets.UTF_8);
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(decryptKey(project), "HmacSHA256"));
    assertThat(environmentKeyDigest(project))
        .isEqualTo("hmac-sha256:" + HexFormat.of().formatHex(mac.doFinal(environmentVariables)));
    assertThat(environmentKeyDigest(project))
        .isNotEqualTo("sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(environmentVariables)));
  }

  @Test
  void digestsTheSameSecretDifferentlyInAnotherDataFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);
    String first = environmentKeyDigest(project);
    Files.delete(project.getDataFolder().resolve("environments/production/state.json"));
    Files.delete(keyFile(project, "production"));

    applyProduction(project, orchestrators);

    assertThat(environmentKeyDigest(project)).startsWith("hmac-sha256:").isNotEqualTo(first);
  }

  @Test
  void keepsTheDigestsAcrossOrchestrators(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);
    String first = environmentKeyDigest(project);

    assertThat(orchestrators.deploy(project, fakes).environment("production").plan().update().await(TIMEOUT).getChanges())
        .isEmpty();
    applyProduction(project, orchestrators);
    assertThat(environmentKeyDigest(project)).isEqualTo(first);
  }

  @Test
  void createsTheKeyOnTheFirstPlanOnly(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    assertThat(keyFile(project, "dev")).doesNotExist();

    orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT);
    String created = Files.readString(keyFile(project, "dev"));
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);

    assertThat(keyFile(project, "dev")).hasContent(created);
    assertThat(project.getDataFolder().resolve("environments/dev/digest-key.json.tmp")).doesNotExist();
  }

  @Test
  void keepsAKeyForEachEnvironment(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);

    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);

    assertThat(Files.readString(keyFile(project, "dev"))).isNotEqualTo(Files.readString(keyFile(project,
        "production")));
    assertThat(project.getDataFolder().resolve("digest-key.json")).doesNotExist();
  }

  @Test
  void keepsOnlyTheCiphertextOfTheKey(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);

    byte[] key = decryptKey(project);
    JsonObject content = new JsonObject(Files.readString(keyFile(project, "production")));
    assertThat(key).hasSize(32);
    assertThat(content.fieldNames()).containsExactly("key");
    assertThat(content.getBinary("key")).isNotEqualTo(key);
    assertThat(Files.readString(keyFile(project, "production"))).doesNotContain(Base64.getEncoder().encodeToString(key))
        .doesNotContain(
            HexFormat.of().formatHex(key));
  }

  @Test
  void failsWhenTheKeyFileIsGoneAndTheStateHasDigests(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);
    Files.delete(keyFile(project, "production"));

    Throwable failure = catchThrowable(
        () -> orchestrators.deploy(project, fakes).environment("production").plan().update().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class)
        .hasMessage(keyFile(project, "production") + " does not exist, and the "
            + "state has digests made with the key in that file. Restore the file from a backup of the data folder.");
    assertThat(keyFile(project, "production")).doesNotExist();
  }

  @Test
  void failsWhenTheKeyCannotBeDecryptedAndNeverShowsTheKey(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);
    byte[] key = decryptKey(project);
    Files.writeString(keyFile(project, "production"), new JsonObject().put("key", "not a ciphertext".getBytes()).encode());

    Throwable failure = catchThrowable(
        () -> orchestrators.deploy(project, fakes).environment("production").plan().update().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(keyFile(project, "production")
        + " holds no key that cloudeko-kms can decrypt: ");
    assertThat(failure.getMessage()).doesNotContain(Base64.getEncoder().encodeToString(key)).doesNotContain(HexFormat
        .of().formatHex(key));
  }

  @Test
  void failsWhenTheKeyFileIsNotJson(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);
    Files.writeString(keyFile(project, "production"), "{");

    assertThat(
        catchThrowable(() -> orchestrators.deploy(project, fakes).environment("production").plan().update().await(TIMEOUT)))
        .isInstanceOf(
            IllegalStateException.class)
        .hasMessageStartingWith(keyFile(project, "production") + " is not JSON: ");
  }

  @Test
  void triesTheKeyAgainAfterAFailure(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyProduction(project, orchestrators);
    String content = Files.readString(keyFile(project, "production"));
    Files.writeString(keyFile(project, "production"), "{");
    Orchestrator orchestrator = new OrchestratorImpl(orchestrators.options(project), orchestrators.read(project),
        orchestrators.factories(fakes));
    vertx.deployVerticle(orchestrator).await(TIMEOUT);
    assertThat(catchThrowable(() -> orchestrator.getApplication().environment("production").plan().update().await(
        TIMEOUT))).isNotNull();

    Files.writeString(keyFile(project, "production"), content);

    assertThat(orchestrator.getApplication().environment("production").plan().update().await(TIMEOUT).getChanges())
        .isEmpty();
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
  }

  private Future<ApplyResult> apply(Environment environment) throws TimeoutException {
    return environment.apply(environment.plan().update().await(TIMEOUT));
  }
}
