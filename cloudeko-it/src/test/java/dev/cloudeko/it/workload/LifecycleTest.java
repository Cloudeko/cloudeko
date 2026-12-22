package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class LifecycleTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private ChainProject chain;
  private Environment dev;

  private WorkloadStatus status(String workload) throws TimeoutException {
    return dev.workload(workload).status().await(TIMEOUT);
  }

  @Test
  void restartsAWorkloadInANewProcess() throws TimeoutException, IOException, InterruptedException {
    long pid = chain.findPid(dev, "base");

    dev.workload("base").restart().await(TIMEOUT);

    assertThat(status("base").getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(chain.findPid(dev, "base")).isNotEqualTo(pid);
    assertThat(ProcessHandle.of(pid)).isEmpty();
    assertThat(chain.get("base")).isEqualTo("base");
  }

  @Test
  void restartsNothingThatDependsOnTheWorkload() throws TimeoutException {
    long middle = chain.findPid(dev, "middle");
    long top = chain.findPid(dev, "top");

    dev.workload("base").restart().await(TIMEOUT);

    assertThat(chain.findPid(dev, "middle")).isEqualTo(middle);
    assertThat(chain.findPid(dev, "top")).isEqualTo(top);
    assertThat(Files.exists(chain.getRuns())).isTrue();
  }

  @Test
  void restartsAOnceSoThatItRunsAgain() throws TimeoutException, IOException {
    dev.workload("report").restart().await(TIMEOUT);

    assertThat(Files.readString(chain.getRuns())).isEqualTo("ran\nran\n");
    assertThat(status("report").getState()).isEqualTo(WorkloadState.SUCCEEDED);
  }

  @Test
  void startsNothingThatRuns() throws TimeoutException {
    long pid = chain.findPid(dev, "base");

    dev.workload("base").start().await(TIMEOUT);

    assertThat(chain.findPid(dev, "base")).isEqualTo(pid);
  }

  @Test
  void runsNoOnceAgainWhoseLastRunSucceeded() throws TimeoutException, IOException {
    dev.workload("report").start().await(TIMEOUT);

    assertThat(Files.readString(chain.getRuns())).isEqualTo("ran\n");
  }

  @Test
  void stopsAWorkloadAndStartsItAgainReady() throws TimeoutException, IOException, InterruptedException {
    long pid = chain.findPid(dev, "base");

    dev.workload("base").stop().await(TIMEOUT);
    WorkloadStatus stopped = status("base");
    dev.workload("base").start().await(TIMEOUT);

    assertThat(stopped.getState()).isEqualTo(WorkloadState.STOPPED);
    assertThat(ProcessHandle.of(pid)).isEmpty();
    assertThat(status("base").getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(chain.findPid(dev, "base")).isNotEqualTo(pid);
    assertThat(chain.get("base")).isEqualTo("base");
  }

  @Test
  void stopsAStoppedWorkload() throws TimeoutException {
    dev.workload("base").stop().await(TIMEOUT);

    dev.workload("base").stop().await(TIMEOUT);

    assertThat(status("base").getState()).isEqualTo(WorkloadState.STOPPED);
  }

  @Test
  void stopsOnlyTheWorkloadItIsAskedFor() throws TimeoutException {
    dev.workload("base").stop().await(TIMEOUT);

    assertThat(List.of(status("middle").getState(), status("top").getState())).containsOnly(WorkloadState.RUNNING);
  }

  @Test
  void keepsTheStateWhenItStopsAndStarts() throws TimeoutException, IOException {
    String state = Files.readString(chain.getState());

    dev.workload("base").stop().await(TIMEOUT);
    dev.workload("base").start().await(TIMEOUT);
    dev.workload("top").restart().await(TIMEOUT);

    assertThat(Files.readString(chain.getState())).isEqualTo(state);
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void startsTheEnvironmentAgainInTheOrderOfItsDependencies() throws TimeoutException, IOException {
    List<Long> pids = List.of(chain.findPid(dev, "base"), chain.findPid(dev, "middle"), chain.findPid(dev, "top"));
    dev.stop().await(TIMEOUT);

    dev.start().await(TIMEOUT);

    assertThat(List.of(status("base").getState(), status("middle").getState(), status("top").getState()))
        .containsOnly(WorkloadState.RUNNING);
    assertThat(List.of(chain.findPid(dev, "base"), chain.findPid(dev, "middle"), chain.findPid(dev, "top")))
        .doesNotContainAnyElementsOf(pids);
    assertThat(chain.findStart(dev, "base")).isBefore(chain.findStart(dev, "middle"));
    assertThat(chain.findStart(dev, "middle")).isBefore(chain.findStart(dev, "top"));
    assertThat(Files.readString(chain.getRuns())).isEqualTo("ran\nran\n");
  }

  @Test
  void startsTheEnvironmentOnlyOnceEachWorkloadIsReady() throws TimeoutException, IOException, InterruptedException {
    dev.stop().await(TIMEOUT);

    dev.start().await(TIMEOUT);

    assertThat(List.of(chain.get("base"), chain.get("middle"), chain.get("top"))).containsExactly("base", "middle",
        "top");
  }

  @Test
  void startsNothingOfAnEnvironmentThatRuns() throws TimeoutException, IOException {
    List<Long> pids = List.of(chain.findPid(dev, "base"), chain.findPid(dev, "middle"), chain.findPid(dev, "top"));

    dev.start().await(TIMEOUT);

    assertThat(List.of(chain.findPid(dev, "base"), chain.findPid(dev, "middle"), chain.findPid(dev, "top")))
        .isEqualTo(pids);
    assertThat(Files.readString(chain.getRuns())).isEqualTo("ran\n");
  }

  @Test
  void failsToStartAWorkloadThatWasNeverApplied() throws TimeoutException {
    dev.plan().destroy().compose(dev::apply).await(TIMEOUT);

    Throwable failure = catchThrowable(() -> dev.workload("base").start().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(
        "The state of the environment dev has no workloads.base. Apply it first.");
    assertThat(status("base").getState()).isEqualTo(WorkloadState.STOPPED);
  }

  @BeforeEach
  void applyChain(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws IOException, TimeoutException {
    chain = new ChainProject(project);
    dev = orchestrators.deploy(project, services).environment("dev");
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
  }
}
