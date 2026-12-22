package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class PlanFailureTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void failsOnOnlyOrReplaceOfAResourceThatDoesNotExist(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().only(new ResourceAddress("workloads.wether")).update().await(TIMEOUT)))
        .isInstanceOf(
            IllegalArgumentException.class)
        .hasMessage(
            "workloads.wether is neither a resource of the target " + dev
                .getTarget() + " nor in the state.");
    assertThat(catchThrowable(() -> dev.plan().replace(new ResourceAddress("artifacts.jav")).update().await(TIMEOUT)))
        .hasMessageStartingWith(
            "artifacts.jav is neither");
  }

  @Test
  void failsOnACycleNamingEachResourceAndItsLine(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    int line = project.append("cloudeko.yaml", "  first:\n    run: once\n    command: [\"${workloads.second.data}\"]\n"
        + "  second:\n    run: once\n    command: [\"${workloads.first.data}\"]\n");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).isInstanceOf(ProjectException.class)
        .hasMessage(project.getFolder().resolve("cloudeko.yaml") + ":" + (line + 2) + ":16: a cycle: workloads.first refers to "
            + "workloads.second at line " + (line + 2) + ", workloads.second refers to workloads.first at line "
            + (line + 5) + ".");
  }

  @Test
  void failsOnACycleThroughWaitFor(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    int line = project.append("cloudeko.yaml", "  first:\n    run: once\n    command: [\"${workloads.second.data}\"]\n"
        + "  second:\n    run: once\n    command: [run]\n    wait_for: [workloads.first]\n");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).hasMessageEndingWith(
        "a cycle: workloads.first refers to workloads.second at line " + (line + 2) + ", workloads.second refers to "
            + "workloads.first at line " + (line + 4) + ".");
  }

  @Test
  void failsOnAResourceThatRefersToItself(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    int line = project.append("cloudeko.yaml", "  loop:\n    run: once\n    command: [\"${workloads.loop.data}\"]\n");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).hasMessageEndingWith(":" + (line + 2)
        + ":16: a cycle: workloads.loop refers to workloads.loop at line " + (line + 2) + ".");
  }

  @Test
  void failsOnWaitForOfAResourceThatDoesNotExist(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    int line = project.append("cloudeko.yaml", "  migrate:\n    run: once\n    command: [migrate]\n"
        + "    wait_for: [workloads.prox]\n");

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes))).isInstanceOf(ProjectException.class)
        .hasMessageEndingWith(":" + (line + 3) + ":16: workloads.migrate.wait_for names workloads.prox, which is not "
            + "a workload of the project.");
  }

  @Test
  void failsOnTheStateOfAnotherEnvironmentInItsFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    Path state = Files.createDirectories(project.getDataFolder().resolve("environments/production")).resolve(
        "state.json");
    Files.copy(project.getDataFolder().resolve("environments/dev/state.json"), state);
    Environment production = orchestrators.deploy(project, fakes).environment("production");

    assertThat(catchThrowable(() -> production.plan().update().await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage(
            state + " holds weather for the "
                + "target " + dev.getTarget() + ", not weather for the target " + production
                    .getTarget()
                + ".");
  }

  @Test
  void failsOnAMachineWhoseTargetIsNotInTargets(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Map<String, String> machine = new LinkedHashMap<>(orchestrators.deploy(project, fakes).environment("dev").getTarget()
        .getLabels());
    machine.remove("env");
    String other = machine.equals(Map.of("os", "windows", "arch", "x64")) ? "{os: linux, arch: x64}"
        : "{os: windows, arch: x64}";
    project.edit("cloudeko.yaml", "targets:\n  - {os: linux,   arch: x64}\n  - {os: linux,   arch: arm64}\n"
        + "  - {os: windows, arch: x64}\n", "targets:\n  - " + other + "\n");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("The project has no target " + new Target().setLabels(machine)
            + ", the target of this machine.");
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }
}
