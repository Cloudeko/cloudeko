package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.runtime.testing.fake.FakeProviderFactory;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class KeyDigestRequestTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final DigestRecordingProvider workloads = new DigestRecordingProvider(new FakeProvider(
      new WorkloadType(), calls));
  private final List<ProviderFactory<?, ?, ?>> factories = List.of(new FakeProviderFactory(new FakeProvider(
      new ArtifactType(), calls)), new FakeProviderFactory(new FakeProvider(new BuildType(), calls)),
      new FakeProviderFactory(new FakeProvider(new SecretType(), calls)), new FakeProviderFactory(workloads));

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  @Test
  void givesTheProviderTheDigestOfEachKeyThatTheStateKeeps(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deployWith(project, factories).environment("dev");

    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    JsonObject stored = project.state("dev").getJsonObject("resources").getJsonObject("workloads.weather").getJsonObject(
        "keys");
    assertThat(workloads.getApplied("workloads.weather")).isEqualTo(stored.getMap()).containsKeys("run", "command",
        "env", "ready");
    assertThat(workloads.getApplied("workloads.weather").values()).allMatch(digest -> digest.startsWith(
        "hmac-sha256:"));
  }

  @Test
  void givesThePlanTheSameDigestsAsTheApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deployWith(project, factories).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    dev.plan().update().await(TIMEOUT);

    assertThat(workloads.getPlanned("workloads.weather")).isEqualTo(workloads.getApplied("workloads.weather"));
  }
}
