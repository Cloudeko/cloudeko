package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.state.StateStoreImpl;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Vertx;
import io.vertx.core.file.AsyncFile;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WorkloadLifecycleTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  private Environment applyDev(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    calls.clear();
    return dev;
  }

  private Long readPid(String address) throws TimeoutException {
    JsonObject attributes = fakeWorkloads.read(new ReadRequest<JsonObject>().setAddress(new ResourceAddress(address)))
        .await(TIMEOUT).getStatus();
    return attributes == null ? null : attributes.getLong("pid");
  }

  private String readState(ProjectFolder project) throws IOException {
    return Files.readString(project.getDataFolder().resolve("environments/dev/state.json"));
  }

  private AsyncFile holdLock(Vertx vertx, ProjectFolder project, Environment dev) throws TimeoutException {
    return new StateStoreImpl(vertx, project.getDataFolder() + "/environments/dev", "weather", "1.0.0", dev.getTarget()).lock()
        .await(TIMEOUT);
  }

  @Test
  void startsNothingThatRuns(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    Long pid = readPid("workloads.weather");

    dev.workload("weather").start().await(TIMEOUT);

    assertThat(calls).isEmpty();
    assertThat(readPid("workloads.weather")).isEqualTo(pid);
  }

  @Test
  void startsAStoppedWorkloadWithTheKeysOfTheLastApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    JsonObject keys = fakeWorkloads.getKeys("workloads.weather");
    dev.workload("weather").stop().await(TIMEOUT);

    dev.workload("weather").start().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather", "apply workloads.weather");
    assertThat(fakeWorkloads.getKeys("workloads.weather")).isEqualTo(keys);
    assertThat(readPid("workloads.weather")).isNotNull();
  }

  @Test
  void startsOnlyTheWorkloadItIsAskedFor(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    dev.stop().await(TIMEOUT);
    calls.clear();

    dev.workload("frontend").start().await(TIMEOUT);

    assertThat(calls).containsExactly("apply workloads.frontend");
  }

  @Test
  void startsWithoutWritingTheState(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException,
      IOException {
    Environment dev = applyDev(project, orchestrators);
    String state = readState(project);
    dev.workload("weather").stop().await(TIMEOUT);

    dev.workload("weather").start().await(TIMEOUT);

    assertThat(readState(project)).isEqualTo(state);
  }

  @Test
  void failsToStartAWorkloadThatWasNeverApplied(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    Throwable failure = catchThrowable(() -> dev.workload("weather").start().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(
        "The state of the environment dev has no workloads.weather. Apply it first.");
    assertThat(calls).isEmpty();
  }

  @Test
  void failsToStartAWorkloadWhoseKeysChangedSinceTheLastApply(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException, IOException {
    applyDev(project, orchestrators).workload("weather").stop().await(TIMEOUT);
    project.edit("cloudeko.yaml", "WEATHER_UPSTREAM: https://api.open-meteo.com",
        "WEATHER_UPSTREAM: https://example.com");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    calls.clear();

    Throwable failure = catchThrowable(() -> dev.workload("weather").start().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(
        "workloads.weather has keys that changed since the last apply: env. Apply first.");
    assertThat(calls).isEmpty();
  }

  @Test
  void failsToStartWhileAnApplyHoldsTheLock(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    dev.workload("weather").stop().await(TIMEOUT);
    calls.clear();
    AsyncFile lock = holdLock(vertx, project, dev);

    Throwable failure = catchThrowable(() -> dev.workload("weather").start().await(TIMEOUT));

    lock.close().await(TIMEOUT);
    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith("Another apply holds the lock");
    assertThat(calls).isEmpty();
  }

  @Test
  void releasesTheLockAfterAStart(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    dev.workload("weather").stop().await(TIMEOUT);
    dev.workload("weather").start().await(TIMEOUT);

    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather", "apply workloads.weather");
  }

  @Test
  void runsAOnceAgainOnlyWhenItsLastRunIsGone(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.workload("migrate-weather").start().await(TIMEOUT);
    List<String> whileKept = List.copyOf(calls);
    dev.workload("migrate-weather").stop().await(TIMEOUT);
    dev.workload("migrate-weather").start().await(TIMEOUT);

    assertThat(whileKept).isEmpty();
    assertThat(calls).containsExactly("delete workloads.migrate-weather", "apply workloads.migrate-weather");
  }

  @Test
  void stopsAWorkloadAndKeepsTheState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = applyDev(project, orchestrators);
    String state = readState(project);

    dev.workload("weather").stop().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather");
    assertThat(fakeWorkloads.isDestroyed("workloads.weather")).isFalse();
    assertThat(fakeWorkloads.getDeleted("workloads.weather")).isEqualTo(project.state("dev").getJsonObject("resources")
        .getJsonObject("workloads.weather").getJsonObject("attributes"));
    assertThat(readState(project)).isEqualTo(state);
    assertThat(readPid("workloads.weather")).isNull();
  }

  @Test
  void stopsNothingThatDependsOnIt(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.workload("weather").stop().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather");
    assertThat(readPid("workloads.frontend")).isNotNull();
  }

  @Test
  void stopsAStoppedWorkload(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    dev.workload("weather").stop().await(TIMEOUT);

    dev.workload("weather").stop().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather", "delete workloads.weather");
    assertThat(readPid("workloads.weather")).isNull();
  }

  @Test
  void stopsNothingBeforeAnApply(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    dev.workload("weather").stop().await(TIMEOUT);

    assertThat(calls).isEmpty();
  }

  @Test
  void failsToStopWhenTheProviderFails(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    fakeWorkloads.failDeletion("workloads.weather");

    Throwable failure = catchThrowable(() -> dev.workload("weather").stop().await(TIMEOUT));

    assertThat(failure).hasMessage("the fake fails to delete workloads.weather");
  }

  @Test
  void restartsARunningWorkloadWithANewProcess(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    Long pid = readPid("workloads.weather");
    JsonObject keys = fakeWorkloads.getKeys("workloads.weather");

    dev.workload("weather").restart().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather", "apply workloads.weather");
    assertThat(readPid("workloads.weather")).isNotNull().isNotEqualTo(pid);
    assertThat(fakeWorkloads.getKeys("workloads.weather")).isEqualTo(keys);
    assertThat(fakeWorkloads.isDestroyed("workloads.weather")).isFalse();
  }

  @Test
  void restartsAStoppedWorkload(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    dev.workload("weather").stop().await(TIMEOUT);
    calls.clear();

    dev.workload("weather").restart().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather", "apply workloads.weather");
  }

  @Test
  void restartsAOnceThatRanBefore(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.workload("migrate-weather").restart().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.migrate-weather", "apply workloads.migrate-weather");
  }

  @Test
  void restartsNothingThatDependsOnIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    Long frontend = readPid("workloads.frontend");

    dev.workload("weather").restart().await(TIMEOUT);

    assertThat(calls).noneMatch(call -> call.endsWith("workloads.frontend") || call.endsWith("workloads.proxy"));
    assertThat(readPid("workloads.frontend")).isEqualTo(frontend);
  }

  @Test
  void failsToRestartBeforeItStopsAnything(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyDev(project, orchestrators);
    project.edit("cloudeko.yaml", "WEATHER_UPSTREAM: https://api.open-meteo.com",
        "WEATHER_UPSTREAM: https://example.com");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    calls.clear();

    Throwable failure = catchThrowable(() -> dev.workload("weather").restart().await(TIMEOUT));

    assertThat(failure).hasMessage("workloads.weather has keys that changed since the last apply: env. Apply first.");
    assertThat(calls).isEmpty();
    assertThat(readPid("workloads.weather")).isNotNull();
  }

  @Test
  void failsToRestartAWorkloadThatWasNeverApplied(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    Throwable failure = catchThrowable(() -> dev.workload("weather").restart().await(TIMEOUT));

    assertThat(failure).hasMessage("The state of the environment dev has no workloads.weather. Apply it first.");
    assertThat(calls).isEmpty();
  }

  @Test
  void failsToRestartWhenTheProcessDoesNotStart(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    fakeWorkloads.fail("workloads.weather");

    Throwable failure = catchThrowable(() -> dev.workload("weather").restart().await(TIMEOUT));

    assertThat(failure).hasMessage("the fake fails to apply workloads.weather");
    assertThat(readPid("workloads.weather")).isNull();
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }
}
