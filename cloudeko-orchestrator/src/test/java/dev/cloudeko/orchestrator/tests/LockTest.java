package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class LockTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final String JAVA_LINUX = "https://github.com/adoptium/temurin25-binaries/releases/download/"
      + "jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_linux_hotspot_25.0.5.1_2.tar.gz";
  private static final String JAVA_LINUX_ARM = "https://github.com/adoptium/temurin25-binaries/releases/download/"
      + "jdk-25.0.5.1%2B2/OpenJDK25U-jdk_aarch64_linux_hotspot_25.0.5.1_2.tar.gz";
  private static final String JAVA_WINDOWS = "https://github.com/adoptium/temurin25-binaries/releases/download/"
      + "jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_windows_hotspot_25.0.5.1_2.zip";
  private static final String TRAEFIK_LINUX = "https://github.com/traefik/traefik/releases/download/v3.5.3/"
      + "traefik_v3.5.3_linux_amd64.tar.gz";
  private static final String TRAEFIK_WINDOWS = "https://github.com/traefik/traefik/releases/download/v3.5.3/"
      + "traefik_v3.5.3_windows_amd64.zip";

  private final List<String> calls = new CopyOnWriteArrayList<>();
  private final List<FakeProvider> fakes = List.of(new FakeProvider(new ArtifactType(), calls), new FakeProvider(
      new BuildType(), calls), new FakeProvider(new SecretType(), calls), new FakeProvider(new WorkloadType(), calls));

  private String digest(String url) {
    return "sha256:" + "%064x".formatted(url.hashCode() & 0xffffffffL);
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  @Test
  void locksTheSha256OfEachDownloadOfEveryTarget(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    ArtifactLock lock = orchestrators.deploy(project, fakes).lock().await(TIMEOUT);

    assertThat(lock.getDigests()).hasSize(15).containsEntry(JAVA_LINUX, digest(JAVA_LINUX)).containsEntry(
        JAVA_LINUX_ARM, digest(JAVA_LINUX_ARM)).containsEntry(JAVA_WINDOWS, digest(JAVA_WINDOWS));
    assertThat(calls).allMatch(call -> call.startsWith("lock artifacts."));
  }

  @Test
  void downloadsEachUrlOnceAcrossTheEnvironments(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    orchestrators.deploy(project, fakes).lock().await(TIMEOUT);

    assertThat(calls).hasSize(15).doesNotHaveDuplicates().contains("lock artifacts.java " + JAVA_LINUX,
        "lock artifacts.java " + JAVA_WINDOWS);
  }

  @Test
  void downloadsAgainOnEachLock(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);
    application.lock().await(TIMEOUT);

    application.lock().await(TIMEOUT);

    assertThat(calls).hasSize(30);
  }

  @Test
  void locksNothingOfATargetThatAResourceDoesNotExistFor(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    project.edit("cloudeko.yaml", "  traefik:\n", "  traefik:\n    when: {os: windows}\n");
    project.edit("cloudeko.yaml", "  proxy:\n", "  proxy:\n    when: {os: windows}\n");

    ArtifactLock lock = orchestrators.deploy(project, fakes).lock().await(TIMEOUT);

    assertThat(lock.getDigests()).hasSize(13).containsKey(TRAEFIK_WINDOWS).doesNotContainKey(TRAEFIK_LINUX);
  }

  @Test
  void locksTheDownloadsOfAResourceOfOneEnvironment(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    project.edit("cloudeko.yaml", "  traefik:\n", "  traefik:\n    when: {env: production}\n");
    project.edit("cloudeko.yaml", "  proxy:\n", "  proxy:\n    when: {env: production}\n");

    ArtifactLock lock = orchestrators.deploy(project, fakes).lock().await(TIMEOUT);

    assertThat(lock.getDigests()).hasSize(15).containsKeys(TRAEFIK_LINUX, TRAEFIK_WINDOWS);
    assertThat(calls).filteredOn(call -> call.startsWith("lock artifacts.traefik ")).hasSize(3);
  }

  @Test
  void failsInABundle(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Application application = orchestrators.deploy(orchestrators.options(project).setBundle(true), orchestrators
        .read(project), orchestrators.factories(fakes));

    assertThat(catchThrowable(() -> application.lock().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("A lock runs in a project folder, and " + project.getFolder() + " is a bundle.");
    assertThat(calls).isEmpty();
  }

  @Test
  void failsOnADownloadWhoseUrlReadsAnotherResource(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    project.edit("cloudeko.yaml", "    path: proxy\n", "    url: \"${builds.weather-jar.dir}/proxy.zip\"\n");

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes).lock().await(TIMEOUT))).hasMessage(
        "artifacts.proxy-config reads other resources in url.");
  }
}
