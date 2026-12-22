package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.runtime.testing.fake.FakeProviderFactory;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class FilesTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final List<ProviderFactory<?, ?, ?>> factories = List.of(
      new FakeProviderFactory(new PackingProvider(new FakeProvider(new ArtifactType(), calls))),
      new FakeProviderFactory(new PackingProvider(new FakeProvider(new BuildType(), calls))),
      new FakeProviderFactory(new FakeProvider(new SecretType(), calls)),
      new FakeProviderFactory(new FakeProvider(new WorkloadType(), calls)));

  private Environment dev(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    return orchestrators.deployWith(project, factories).environment("dev");
  }

  private Environment applied(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    return dev;
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  @Test
  void findsTheFilesOfAResourceThroughItsProvider(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Map<String, String> files = applied(project, orchestrators).files(new ResourceAddress("artifacts.java")).await(
        TIMEOUT);

    assertThat(files).containsExactly(Map.entry("artifacts/java", "/artifacts/java"));
  }

  @Test
  void findsTheFilesOfAResourceThatReadsAnother(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Map<String, String> files = applied(project, orchestrators).files(new ResourceAddress("builds.frontend-modules"))
        .await(TIMEOUT);

    assertThat(files).containsExactly(Map.entry("builds/frontend-modules", "/builds/frontend-modules"));
  }

  @Test
  void findsNoFilesOfAResourceWhoseProviderFindsNone(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Map<String, String> files = applied(project, orchestrators).files(new ResourceAddress("workloads.weather"))
        .await(TIMEOUT);

    assertThat(files).isEmpty();
  }

  @Test
  void failsOnAResourceThatIsNotInTheState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);

    assertThat(catchThrowable(() -> dev.files(new ResourceAddress("artifacts.java")).await(TIMEOUT))).isInstanceOf(
        IllegalArgumentException.class).hasMessage(
            "artifacts.java is not a resource in the state of the environment, so it has no files.");
  }

  @Test
  void failsOnAResourceThatTheProjectDoesNotHave(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    assertThat(catchThrowable(() -> dev.files(new ResourceAddress("artifacts.extras")).await(TIMEOUT))).isInstanceOf(
        IllegalArgumentException.class).hasMessage(
            "artifacts.extras is not a resource in the state of the environment, so it has no files.");
  }

  @Test
  void failsOnAResourceThatDoesNotExistForTheTarget(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators);
    project.edit("cloudeko.yaml", "  traefik:\n", "  traefik:\n    when: {env: production}\n");
    project.edit("cloudeko.yaml", "  proxy:\n", "  proxy:\n    when: {env: production}\n");
    Environment redeployed = dev(project, orchestrators);

    assertThat(dev.files(new ResourceAddress("artifacts.traefik")).await(TIMEOUT)).isNotEmpty();
    assertThat(catchThrowable(() -> redeployed.files(new ResourceAddress("artifacts.traefik")).await(TIMEOUT)))
        .hasMessage("artifacts.traefik is not a resource in the state of the environment, so it has no files.");
  }

  @Test
  void failsOnAResourceThatReadsWhatTheStateDoesNotHold(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().needed(List.of(new ResourceAddress("builds.weather-jar"))).update().await(TIMEOUT)).await(
        TIMEOUT);
    project.edit("cloudeko.yaml", "    dir: weather\n", "    dir: \"${artifacts.node.dir}\"\n");

    assertThat(catchThrowable(() -> dev(project, orchestrators).files(new ResourceAddress("builds.weather-jar"))
        .await(TIMEOUT))).isInstanceOf(IllegalStateException.class).hasMessage(
            "builds.weather-jar has keys that read attributes the state does not have: dir.");
  }
}
