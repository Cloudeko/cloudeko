package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WorkloadsTest {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private int port;

  private void apply(Environment dev) throws TimeoutException {
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
  }

  private List<LogLine> read(Environment dev, String workload, int lines) throws TimeoutException {
    return dev.workload(workload).logging().last(lines).await(TIMEOUT);
  }

  @Test
  void listsTheWorkloadsOfTheState(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    assertThat(dev.workloads().await(TIMEOUT)).isEmpty();

    apply(dev);

    assertThat(dev.workloads().await(TIMEOUT)).extracting(Workload::getName).containsExactlyInAnyOrder(
        "migrate", "web", "client");
  }

  @Test
  void hasTheStatusOfARunningWorkload(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);

    WorkloadStatus status = dev.workload("web").status().await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(status.getPid()).isPositive();
    assertThat(status.getData()).isEqualTo(project.getDataFolder().resolve("environments/dev/workloads/web").toString());
    assertThat(status.getExit()).isNull();
  }

  @Test
  void hasTheStatusOfAWorkloadThatRanOnce(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);

    WorkloadStatus status = dev.workload("migrate").status().await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.SUCCEEDED);
    assertThat(status.getExit()).isZero();
    assertThat(status.getPid()).isNull();
  }

  @Test
  void hasTheStatusOfAWorkloadThatFailed(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "echo migrated > migrated.txt", "exit 2");
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);

    assertThat(catchThrowable(() -> dev.plan().update().compose(dev::apply).await(TIMEOUT))).isNotNull();

    WorkloadStatus status = dev.workload("migrate").status().await(TIMEOUT);
    assertThat(status.getState()).isEqualTo(WorkloadState.FAILED);
    assertThat(status.getExit()).isEqualTo(2);
  }

  @Test
  void hasTheStatusOfAWorkloadThatNeverRan(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    WorkloadStatus status = dev.workload("web").status().await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.STOPPED);
    assertThat(status.getPid()).isNull();
    assertThat(status.getExit()).isNull();
  }

  @Test
  void readsTheLastLinesOfAWorkload(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);

    List<LogLine> lines = read(dev, "web", 10);

    assertThat(lines).singleElement().satisfies(line -> {
      assertThat(line.getWorkload()).isEqualTo("web");
      assertThat(line.getStream()).isEqualTo(LogStream.STDOUT);
      assertThat(line.getText()).isEqualTo("listening on " + port);
      assertThat(line.getTime()).isNotNull();
    });
  }

  @Test
  void readsBothStreamsOfAWorkload(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "echo migrated > migrated.txt", "echo out; echo err >&2; echo migrated > migrated.txt");
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);

    List<LogLine> lines = read(dev, "migrate", 10);

    assertThat(lines).extracting(LogLine::getStream, LogLine::getText).containsExactlyInAnyOrder(
        tuple(LogStream.STDOUT, "out"), tuple(
            LogStream.STDERR, "err"));
  }

  @Test
  void readsNoLinesWhenNoneAreAsked(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);

    assertThat(read(dev, "migrate", 0)).isEmpty();
  }

  @Test
  void readsOnlyTheLastLinesAsked(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "echo migrated > migrated.txt", "echo one; echo two; echo three");
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);

    assertThat(read(dev, "migrate", 2)).extracting(LogLine::getText).containsExactly("two",
        "three");
  }

  @Test
  void streamsNoLineWrittenBeforeAndEndsWhenTheWorkloadIsDestroyed(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    apply(dev);
    Future<List<LogLine>> followed = dev.workload("web").logging().stream().compose(stream -> stream.collect(
        Collectors.toList()));

    dev.plan().destroy().compose(dev::apply).await(TIMEOUT);

    assertThat(followed.await(TIMEOUT)).isEmpty();
  }

  @Test
  void failsToReadTheLinesOfAWorkloadThatNeverRan(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    assertThat(catchThrowable(() -> read(dev, "web", 10))).isInstanceOf(
        IllegalStateException.class).hasMessage("workloads.web has no logs, as it has not run.");
  }

  @Test
  void setsListsAndDeletesSecrets(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);

    assertThat(dev.secrets().await(TIMEOUT)).containsExactly("token");
    dev.secret("token").delete().await(TIMEOUT);
    assertThat(dev.secrets().await(TIMEOUT)).isEmpty();
  }

  @Test
  void keepsASecretForEveryOrchestratorOfTheDataFolder(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);

    dev = orchestrators.deploy(project, services).environment("dev");

    assertThat(dev.secrets().await(TIMEOUT)).containsExactly("token");
    assertThat(Files.readString(project.getDataFolder().resolve("environments/dev/secrets.json"))).doesNotContain("s3cret");
  }

  @BeforeEach
  void writeProject(ProjectFolder project) throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    project.copy("hello").file("dev.vars.yaml", "java: " + JAVA + "\nport: " + port + "\n");
  }
}
