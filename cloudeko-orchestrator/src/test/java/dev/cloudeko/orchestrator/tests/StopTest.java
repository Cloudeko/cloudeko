package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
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
class StopTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final List<String> WORKLOADS = List.of("workloads.state", "workloads.pubsub",
      "workloads.migrate-weather", "workloads.weather", "workloads.frontend", "workloads.proxy");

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

  private String readState(ProjectFolder project) throws IOException {
    return Files.readString(project.getDataFolder().resolve("environments/dev/state.json"));
  }

  @Test
  void deletesTheProcessOfEveryWorkloadInTheState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.stop().await(TIMEOUT);

    assertThat(calls).containsExactlyInAnyOrderElementsOf(WORKLOADS.stream().map(address -> "delete " + address)
        .toList());
  }

  @Test
  void givesEachWorkloadItsAttributesInTheState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.stop().await(TIMEOUT);

    assertThat(WORKLOADS).allSatisfy(address -> assertThat(fakeWorkloads.getDeleted(address)).isEqualTo(project
        .state("dev").getJsonObject("resources").getJsonObject(address).getJsonObject("attributes")));
  }

  @Test
  void destroysNoWorkload(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.stop().await(TIMEOUT);

    assertThat(WORKLOADS).noneMatch(fakeWorkloads::isDestroyed);
  }

  @Test
  void keepsTheStateAsItIs(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException,
      IOException {
    Environment dev = applyDev(project, orchestrators);
    String state = readState(project);

    dev.stop().await(TIMEOUT);

    assertThat(readState(project)).isEqualTo(state);
  }

  @Test
  void deletesNoArtifactBuildOrSecret(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.stop().await(TIMEOUT);

    assertThat(calls).allMatch(call -> call.startsWith("delete workloads."));
    assertThat(List.of(fakeArtifacts, fakeBuilds, fakeSecrets)).allSatisfy(fake -> assertThat(project.state("dev")
        .getJsonObject("resources")
        .fieldNames()).allSatisfy(address -> assertThat(fake.getDeleted(address)).isNull()));
  }

  @Test
  void plansAndStartsOnlyTheWorkloadsAgain(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    int started = fakeWorkloads.getStarted();
    dev.stop().await(TIMEOUT);

    List<ResourceChange> changes = dev.plan().update().await(TIMEOUT).getChanges();
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(changes).extracting(change -> change.getAddress().toString()).containsExactlyInAnyOrderElementsOf(
        WORKLOADS);
    assertThat(changes).allMatch(change -> change.getAction() == ChangeAction.CREATE);
    assertThat(fakeWorkloads.getStarted()).isEqualTo(started + WORKLOADS.size());
    assertThat(dev.plan().update().await(TIMEOUT).isEmpty()).isTrue();
  }

  @Test
  void succeedsWhenAProcessIsAlreadyGone(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    fakeWorkloads.forget("workloads.weather");

    dev.stop().await(TIMEOUT);

    assertThat(calls).hasSize(WORKLOADS.size()).contains("delete workloads.weather");
  }

  @Test
  void succeedsTwice(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    dev.stop().await(TIMEOUT);

    dev.stop().await(TIMEOUT);

    assertThat(calls).hasSize(2 * WORKLOADS.size());
  }

  @Test
  void deletesAWorkloadThatTheConfigNoLongerHasForTheTarget(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException, IOException {
    applyDev(project, orchestrators);
    project.edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    when: {env: production}\n"
        + "    run: always\n");

    orchestrators.deploy(project, fakes).environment("dev").stop().await(TIMEOUT);

    assertThat(calls).contains("delete workloads.proxy").hasSize(WORKLOADS.size());
  }

  @Test
  void deletesNothingWithAnEmptyState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    dev.stop().await(TIMEOUT);

    assertThat(calls).isEmpty();
    assertThat(project.getDataFolder().resolve("environments/dev/state.json")).doesNotExist();
  }

  @Test
  void failsWithTheFailureOfAWorkloadOnceEachWasAsked(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    fakeWorkloads.failDeletion("workloads.weather");

    Throwable failure = catchThrowable(() -> dev.stop().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(
        "the fake fails to delete workloads.weather");
    assertThat(calls).hasSize(WORKLOADS.size());
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }
}
