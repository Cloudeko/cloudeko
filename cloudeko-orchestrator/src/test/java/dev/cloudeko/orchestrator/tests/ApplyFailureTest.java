package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.graph.ApplyException;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ApplyFailureTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void failsWhenTheStateChangedSinceThePlan(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Plan first = dev.plan().update().await(TIMEOUT);
    Plan second = dev.plan().update().await(TIMEOUT);
    dev.apply(first).await(TIMEOUT);

    assertThat(catchThrowable(() -> dev.apply(second).await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("The state changed since the plan: its serial is 15, and the plan was made at 0.");
  }

  @Test
  void failsASecondApplyWhileTheFirstHoldsTheLock(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Promise<Void> gate = Promise.promise();
    fakeArtifacts.hold(gate);
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Plan first = dev.plan().update().await(TIMEOUT);
    Plan second = dev.plan().update().await(TIMEOUT);
    Future<ApplyResult> applying = dev.apply(first);
    while (fakeArtifacts.getStarted() < 1) {
      vertx.timer(10).await(TIMEOUT);
    }

    assertThat(catchThrowable(() -> dev.apply(second).await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage(
            "Another apply holds the lock " + project.getFolder().resolve(".cloudeko/environments/dev/state.lock") + ".");
    gate.complete();
    applying.await(TIMEOUT);
  }

  @Test
  void releasesTheLockAfterAFailedApply(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    fakeWorkloads.fail("workloads.weather");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    catchThrowable(() -> dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT));
    FakeProvider workloads = new FakeProvider(new WorkloadType(), calls);
    Environment again = orchestrators.deploy(project, List.of(fakeArtifacts, fakeBuilds, fakeSecrets,
        workloads)).environment("dev");

    ApplyResult result = again.apply(again.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(result.getChanges()).isNotEmpty();
  }

  @Test
  void stopsAtAFailedResourceAndKeepsWhatWasApplied(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    fakeWorkloads.fail("workloads.weather");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Plan plan = dev.plan().update().await(TIMEOUT);

    Throwable failure = catchThrowable(() -> dev.apply(plan).await(TIMEOUT));

    assertThat(failure).isInstanceOf(ApplyException.class).hasMessage(
        "workloads.weather failed: the fake fails to apply workloads.weather");
    assertThat(((ApplyException) failure).getAddress()).hasToString("workloads.weather");
    assertThat(calls).doesNotContain("apply workloads.frontend", "apply workloads.proxy");
    assertThat(project.state("dev").getJsonObject("resources").fieldNames()).contains("workloads.state", "artifacts.java")
        .doesNotContain("workloads.weather", "workloads.frontend");
  }

  @Test
  void failsOnAKeyThatIsStillUnknownAtItsApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    int line = project.append("cloudeko.yaml", "\n  watcher:\n    run: once\n    command: [watch, \"exit-${workloads.state"
        + ".exit}\"]\n");

    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Plan plan = dev.plan().update().await(TIMEOUT);

    assertThat(catchThrowable(() -> dev.apply(plan).await(TIMEOUT))).isInstanceOf(ApplyException.class).hasMessage(
        "workloads.watcher failed: " + project.getFolder().resolve("cloudeko.yaml") + ":" + (line + 2)
            + ":5: workloads.watcher "
            + "has keys that read attributes that are still unknown: command.");
  }

  @Test
  void failsOnAPlanForAnotherTarget(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Plan plan = dev.plan().update().await(TIMEOUT);
    Target other = new Target().addLabel("os", "windows").addLabel("arch", "x64").addLabel("env", "dev");

    assertThat(catchThrowable(() -> dev.apply(plan.setTarget(other)).await(TIMEOUT)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The plan is for the target " + other + ", and the environment's target is " + dev.getTarget()
            + ".");
    assertThat(calls).isEmpty();
  }

  @Test
  void failsOnAKeyThatChangedSinceThePlan(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Plan plan = orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT);
    project.edit("dev.vars.yaml", "memory: 256m", "memory: 1g");
    Environment edited = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> edited.apply(plan).await(TIMEOUT))).isInstanceOf(ApplyException.class)
        .hasMessage("workloads.weather failed: workloads.weather has keys that changed since the plan: command. Plan again.");
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }
}
