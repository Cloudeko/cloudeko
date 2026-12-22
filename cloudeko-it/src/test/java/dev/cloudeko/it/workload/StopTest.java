package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.RemoveProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class StopTest {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private Environment applyDev(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    return dev;
  }

  private List<Process> findProcesses(ServiceDeployment services) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList().stream().filter(process -> process.getId().startsWith("hello/")).toList();
  }

  private List<String> listFiles(Path folder) throws IOException {
    try (Stream<Path> files = Files.walk(folder)) {
      return files.map(file -> folder.relativize(file) + " " + file.toFile().lastModified()).sorted().toList();
    }
  }

  @Test
  void stopsAndRemovesEveryProcess(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators, services);
    long pid = dev.workload("web").status().await(TIMEOUT).getPid();

    dev.stop().await(TIMEOUT);

    assertThat(findProcesses(services)).isEmpty();
    assertThat(ProcessHandle.of(pid)).isEmpty();
    assertThat(dev.workload("web").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.STOPPED);
  }

  @Test
  void keepsTheStateAsItIs(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException, IOException {
    Environment dev = applyDev(project, orchestrators, services);
    String state = Files.readString(project.getDataFolder().resolve("environments/dev/state.json"));

    dev.stop().await(TIMEOUT);

    assertThat(Files.readString(project.getDataFolder().resolve("environments/dev/state.json"))).isEqualTo(state);
    assertThat(dev.workloads().await(TIMEOUT)).hasSize(3);
  }

  @Test
  void keepsTheBuildsAndTheDataOfEachWorkload(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException, IOException {
    Environment dev = applyDev(project, orchestrators, services);
    List<String> files = listFiles(project.getDataFolder());

    dev.stop().await(TIMEOUT);

    assertThat(listFiles(project.getDataFolder())).isEqualTo(files).anyMatch(file -> file.startsWith(Path.of("cache",
        "builds") + " ")).anyMatch(file -> file.startsWith(Path.of("environments", "dev", "workloads", "migrate",
            "migrated.txt") + " "));
  }

  @Test
  void succeedsWhenAProcessIsAlreadyGone(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators, services);
    services.getSupervisor().stopProcess(StopProcessRequest.newBuilder().setId("hello/dev/web").setTimeout(
        com.google.protobuf.Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);
    services.getSupervisor().removeProcess(RemoveProcessRequest.newBuilder().setId("hello/dev/web").build()).await(
        TIMEOUT);

    dev.stop().await(TIMEOUT);

    assertThat(findProcesses(services)).isEmpty();
  }

  @Test
  void removesAProcessThatAlreadyExited(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators, services);
    services.getSupervisor().stopProcess(StopProcessRequest.newBuilder().setId("hello/dev/web").setTimeout(
        com.google.protobuf.Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);

    dev.stop().await(TIMEOUT);

    assertThat(findProcesses(services)).isEmpty();
  }

  @Test
  void plansAndStartsEveryWorkloadAgain(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators, services);
    long pid = dev.workload("web").status().await(TIMEOUT).getPid();
    dev.stop().await(TIMEOUT);

    List<ResourceChange> changes = dev.plan().update().await(TIMEOUT).getChanges();
    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    assertThat(changes).extracting(change -> change.getAddress().toString()).containsExactlyInAnyOrder(
        "workloads.migrate", "workloads.web", "workloads.client");
    assertThat(changes).allMatch(change -> change.getAction() == ChangeAction.CREATE);
    WorkloadStatus web = dev.workload("web").status().await(TIMEOUT);
    assertThat(web.getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(web.getPid()).isNotEqualTo(pid);
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @BeforeEach
  void writeProject(ProjectFolder project) throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      project.copy("hello").file("dev.vars.yaml", "java: " + JAVA + "\nport: " + socket.getLocalPort() + "\n");
    }
  }
}
