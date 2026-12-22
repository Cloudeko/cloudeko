package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class EnvironmentStartTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final List<String> WORKLOADS = List.of("workloads.state", "workloads.pubsub",
      "workloads.migrate-weather", "workloads.weather", "workloads.frontend", "workloads.proxy");

  private final List<String> calls = new CopyOnWriteArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  private Environment applyAndStopDev(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    dev.stop().await(TIMEOUT);
    calls.clear();
    return dev;
  }

  private void assertBefore(String first, String second) {
    assertThat(calls.indexOf("apply " + first)).as(first + " before " + second).isNotNegative().isLessThan(calls
        .indexOf("apply " + second));
  }

  @Test
  void startsEveryStoppedWorkloadOfTheState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyAndStopDev(project, orchestrators);

    dev.start().await(TIMEOUT);

    assertThat(calls).containsExactlyInAnyOrderElementsOf(WORKLOADS.stream().map(address -> "apply " + address)
        .toList());
  }

  @Test
  void startsEachWorkloadAfterWhatItReadsAndWaitsFor(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyAndStopDev(project, orchestrators);

    dev.start().await(TIMEOUT);

    assertBefore("workloads.state", "workloads.weather");
    assertBefore("workloads.pubsub", "workloads.weather");
    assertBefore("workloads.migrate-weather", "workloads.weather");
    assertBefore("workloads.weather", "workloads.frontend");
    assertBefore("workloads.pubsub", "workloads.frontend");
    assertBefore("workloads.frontend", "workloads.proxy");
  }

  @Test
  void waitsForAWorkloadToStartBeforeWhatWaitsForIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, InterruptedException {
    Environment dev = applyAndStopDev(project, orchestrators);
    Promise<Void> gate = Promise.promise();
    fakeWorkloads.hold(gate);

    Future<Void> started = dev.start();
    Thread.sleep(300);
    List<String> whileHeld = List.copyOf(calls);
    gate.complete();
    started.await(TIMEOUT);

    assertThat(whileHeld).containsExactlyInAnyOrder("apply workloads.state", "apply workloads.pubsub",
        "apply workloads.migrate-weather");
    assertThat(calls).hasSize(WORKLOADS.size());
  }

  @Test
  void startsNothingWhenEveryWorkloadRuns(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    calls.clear();

    dev.start().await(TIMEOUT);

    assertThat(calls).isEmpty();
  }

  @Test
  void startsOnlyTheWorkloadsThatDoNotRun(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    dev.workload("frontend").stop().await(TIMEOUT);
    dev.workload("state").stop().await(TIMEOUT);
    calls.clear();

    dev.start().await(TIMEOUT);

    assertThat(calls).containsExactlyInAnyOrder("apply workloads.state", "apply workloads.frontend");
  }

  @Test
  void startsNothingBeforeAnApply(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    dev.start().await(TIMEOUT);

    assertThat(calls).isEmpty();
  }

  @Test
  void keepsTheStateAsItIs(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException,
      IOException {
    Environment dev = applyAndStopDev(project, orchestrators);
    String state = Files.readString(project.getDataFolder().resolve("environments/dev/state.json"));

    dev.start().await(TIMEOUT);

    assertThat(Files.readString(project.getDataFolder().resolve("environments/dev/state.json"))).isEqualTo(state);
  }

  @Test
  void startsNoArtifactBuildOrSecret(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyAndStopDev(project, orchestrators);

    dev.start().await(TIMEOUT);

    assertThat(calls).allMatch(call -> call.startsWith("apply workloads."));
  }

  @Test
  void startsNothingThatDependsOnAWorkloadThatFailed(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyAndStopDev(project, orchestrators);
    fakeWorkloads.fail("workloads.weather");

    Throwable failure = catchThrowable(() -> dev.start().await(TIMEOUT));

    assertThat(failure).hasMessage("the fake fails to apply workloads.weather");
    assertThat(calls).doesNotContain("apply workloads.frontend", "apply workloads.proxy");
  }

  @Test
  void failsWhenAWorkloadChangedSinceTheLastApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    applyAndStopDev(project, orchestrators);
    project.edit("cloudeko.yaml", "PORT: \"8082\"", "PORT: \"8083\"");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    calls.clear();

    Throwable failure = catchThrowable(() -> dev.start().await(TIMEOUT));

    assertThat(failure).hasMessage("workloads.frontend has keys that changed since the last apply: env. Apply first.");
    assertThat(calls).doesNotContain("apply workloads.frontend", "apply workloads.proxy");
  }

  @Test
  void startsAgainAfterAStopOfTheEnvironment(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyAndStopDev(project, orchestrators);
    dev.start().await(TIMEOUT);
    dev.stop().await(TIMEOUT);
    calls.clear();

    dev.start().await(TIMEOUT);

    assertThat(calls).hasSize(WORKLOADS.size()).allMatch(call -> call.startsWith("apply "));
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }
}
