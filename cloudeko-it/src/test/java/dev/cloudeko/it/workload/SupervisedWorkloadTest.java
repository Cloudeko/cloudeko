package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SupervisedWorkloadTest {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private String url;
  private HttpClient client;

  @BeforeEach
  void createClient(Vertx vertx) {
    client = vertx.createHttpClient();
  }

  @BeforeEach
  void writeProject(ProjectFolder project) throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      url = "http://127.0.0.1:" + socket.getLocalPort();
      project.copy("hello").file("dev.vars.yaml", "java: " + JAVA + "\nport: " + socket.getLocalPort() + "\n");
    }
  }

  private String get() throws TimeoutException {
    return client.request(new RequestOptions().setAbsoluteURI(url)).compose(request -> request.send().compose(
        HttpClientResponse::body)).await(TIMEOUT).toString();
  }

  @Test
  void leavesAWorkloadStoppedOutsideTheOrchestratorUntilItIsReplaced(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    services.getSupervisor()
        .stopProcess(StopProcessRequest.newBuilder().setId("hello/dev/web").setTimeout(com.google.protobuf.Duration
            .newBuilder().setSeconds(5)).build())
        .await(TIMEOUT);

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(dev.workload("web").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.STARTING);
    Plan plan = dev.plan().replace(new ResourceAddress("workloads.web")).update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString()).containsExactly("workloads.web");
    assertThat(dev.workload("web").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.RUNNING);
  }

  @Test
  void hasTheSupervisorStartAKilledWorkloadAgain(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.secret("token").set(Buffer.buffer("s3cret")).await(TIMEOUT);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    WorkloadStatus before = dev.workload("web").status().await(TIMEOUT);
    ProcessHandle.of(before.getPid()).orElseThrow().destroyForcibly();

    WorkloadStatus after = dev.workload("web").status().await(TIMEOUT);
    while (after.getRestarts() == 0 || after.getState() != WorkloadState.RUNNING) {
      vertx.timer(100).await(TIMEOUT);
      after = dev.workload("web").status().await(TIMEOUT);
    }

    assertThat(before.getRestarts()).isZero();
    assertThat(after.getRestarts()).isEqualTo(1);
    assertThat(after.getPid()).isNotEqualTo(before.getPid());
    String body = null;
    while (body == null) {
      try {
        body = get();
      } catch (Exception failure) {
        vertx.timer(100).await(TIMEOUT);
      }
    }
    assertThat(body).isEqualTo("hello s3cret 1.0");
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(dev.workload("migrate").status().await(TIMEOUT).getRestarts()).isZero();
  }
}
