package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProvider;
import dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProviderFactory;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.RemoveProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ProcessStatusTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final ResourceAddress WEB = new ResourceAddress("workloads.web");
  private static final ResourceAddress MIGRATE = new ResourceAddress("workloads.migrate");

  private Vertx vertx;
  private SupervisorWorkloadProvider provider;
  private WorkloadSpecification server;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) throws URISyntaxException,
      IOException {
    this.vertx = vertx;
    provider = new SupervisorWorkloadProviderFactory().create(vertx, new ProviderOptions()
        .setSupervisorSocket(services.getSupervisorSocket())
        .setProjectFolder(project.getFolder().toString())
        .setDataFolder(project.getDataFolder().toString())
        .setEnvironmentFolder(project.getDataFolder() + "/environments/dev")
        .setRuntimeFolder(project.getRuntimeFolder().toString())
        .setApplication("weather")
        .setEnvironment("dev"));
    TestPrograms programs = new TestPrograms();
    int port = programs.findFreePort();
    server = new WorkloadType().specify(new Workload("web").setRun("always").setCommand(programs.getTcpServer(port))
        .setReady(new TcpReadyCheck(new Literal<>("127.0.0.1:" + port))), new FakeKeyReader());
  }

  private WorkloadStatus apply(ResourceAddress address, WorkloadSpecification specification) throws TimeoutException {
    return provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(address)
        .setSpecification(specification)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private WorkloadSpecification specifyTask(String script) {
    return new WorkloadType().specify(new Workload("migrate").setRun("once").setCommand(List.of("/bin/sh", "-c",
        script)), new FakeKeyReader());
  }

  private void remove(ServiceDeployment services) throws TimeoutException {
    services.getSupervisor().stopProcess(StopProcessRequest.newBuilder().setId("weather/dev/web").setTimeout(
        com.google.protobuf.Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);
    services.getSupervisor().removeProcess(RemoveProcessRequest.newBuilder().setId("weather/dev/web").build()).await(
        TIMEOUT);
  }

  private long killAndAwaitRestart(WorkloadStatus prior) throws TimeoutException {
    ProcessHandle.of(prior.getPid()).orElseThrow().destroyForcibly();
    return awaitRestart(prior).await(TIMEOUT);
  }

  private Future<Long> awaitRestart(WorkloadStatus prior) {
    return provider.status(WEB, prior).compose(status -> status.getState() == WorkloadState.RUNNING && !status
        .getPid().equals(prior.getPid()) ? Future.succeededFuture(status.getPid())
            : vertx.timer(100).compose(_ -> awaitRestart(prior)));
  }

  @Test
  void showsAnAlwaysThatRuns() throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);

    WorkloadStatus status = provider.status(WEB, prior).await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(status.getPid()).isEqualTo(prior.getPid());
    assertThat(status.getData()).isEqualTo(prior.getData());
    assertThat(status.getRestarts()).isZero();
  }

  @Test
  void countsTheRestartsOfTheSupervisor() throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);
    long pid = killAndAwaitRestart(prior);

    WorkloadStatus status = provider.status(WEB, prior).await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(status.getPid()).isEqualTo(pid);
    assertThat(status.getRestarts()).isEqualTo(1);
  }

  @Test
  void showsAOnceThatSucceeded() throws TimeoutException {
    WorkloadStatus prior = apply(MIGRATE, specifyTask("true"));

    WorkloadStatus status = provider.status(MIGRATE, prior).await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.SUCCEEDED);
    assertThat(status.getExit()).isZero();
    assertThat(status.getPid()).isNull();
  }

  @Test
  void showsAOnceThatFailedWithItsExitCode() throws TimeoutException {
    catchThrowable(() -> apply(MIGRATE, specifyTask("exit 3")));

    WorkloadStatus status = provider.status(MIGRATE, null).await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.FAILED);
    assertThat(status.getExit()).isEqualTo(3);
  }

  @Test
  void showsAWorkloadTheSupervisorNoLongerHasAsStoppedWithItsDataFolder(ServiceDeployment services)
      throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);
    remove(services);

    WorkloadStatus status = provider.status(WEB, prior).await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.STOPPED);
    assertThat(status.getData()).isEqualTo(prior.getData());
    assertThat(status.getPid()).isNull();
  }

  @Test
  void showsAWorkloadWithoutStateOrProcessAsStopped() throws TimeoutException {
    WorkloadStatus status = provider.status(WEB, null).await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.STOPPED);
    assertThat(status.getData()).isNull();
    assertThat(status.getRestarts()).isZero();
  }
}
