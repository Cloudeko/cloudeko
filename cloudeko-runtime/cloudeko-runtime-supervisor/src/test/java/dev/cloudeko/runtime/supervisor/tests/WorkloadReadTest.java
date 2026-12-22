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
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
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
class WorkloadReadTest {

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

  private WorkloadStatus read(ResourceAddress address, WorkloadStatus prior) throws TimeoutException {
    return provider.read(new ReadRequest<WorkloadStatus>().setAddress(address).setPrior(prior)).map(
        ReadResponse::getStatus).await(TIMEOUT);
  }

  private void stop(ServiceDeployment services) throws TimeoutException {
    services.getSupervisor().stopProcess(StopProcessRequest.newBuilder().setId("weather/dev/web").setTimeout(
        com.google.protobuf.Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);
  }

  private void remove(ServiceDeployment services) throws TimeoutException {
    stop(services);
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
  void readsAnAlwaysWhileItRunsAsItWasApplied() throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);

    assertThat(read(WEB, prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsTheNewPidOfAnAlwaysThatTheSupervisorStartedAgain() throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);
    long pid = killAndAwaitRestart(prior);

    WorkloadStatus current = read(WEB, prior);

    assertThat(pid).isNotEqualTo(prior.getPid());
    assertThat(current.toJson()).isEqualTo(prior.toJson().put("pid", pid));
  }

  @Test
  void readsAnAlwaysThatExitedAsItWas(ServiceDeployment services) throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);
    stop(services);

    assertThat(read(WEB, prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsAOnceThatSucceededAsItWas() throws TimeoutException {
    WorkloadStatus prior = apply(MIGRATE, specifyTask("true"));

    assertThat(read(MIGRATE, prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsNothingOfAOnceWhoseProcessFailedSoThatItRunsAgain(ProjectFolder project) throws TimeoutException {
    WorkloadStatus prior = new WorkloadStatus().setData(project.getDataFolder() + "/environments/dev/workloads/migrate")
        .setStop("10s")
        .setExit(0);
    catchThrowable(() -> apply(MIGRATE, specifyTask("exit 3")));

    assertThat(read(MIGRATE, prior)).isNull();
  }

  @Test
  void readsNothingOfAWorkloadTheSupervisorNoLongerHas(ServiceDeployment services) throws TimeoutException {
    WorkloadStatus prior = apply(WEB, server);
    remove(services);

    assertThat(read(WEB, prior)).isNull();
  }

  @Test
  void readsNothingOfAWorkloadThatNeverRan() throws TimeoutException {
    assertThat(read(WEB, new WorkloadStatus().setPid(7L).setStop("10s"))).isNull();
  }
}
