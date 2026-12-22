package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.SocketReadyCheck;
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
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class ReadyCheckTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final List<String> EXIT_AFTER_A_SECOND = List.of("/bin/sh", "-c", "sleep 1; exit 3");

  private SupervisorWorkloadProvider provider;
  private TestPrograms programs;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) throws URISyntaxException {
    provider = new SupervisorWorkloadProviderFactory().create(vertx, new ProviderOptions()
        .setSupervisorSocket(services.getSupervisorSocket())
        .setProjectFolder(project.getFolder().toString())
        .setDataFolder(project.getDataFolder().toString())
        .setEnvironmentFolder(project.getDataFolder() + "/environments/dev")
        .setRuntimeFolder(project.getRuntimeFolder().toString())
        .setApplication("weather")
        .setEnvironment("dev"));
    programs = new TestPrograms();
  }

  private WorkloadStatus apply(List<String> command, ReadyCheck ready) throws TimeoutException {
    Workload workload = new Workload("web").setRun("always").setCommand(command).setReady(ready);
    WorkloadSpecification specification = new WorkloadType().specify(workload, new FakeKeyReader());
    return provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(workload.getAddress())
        .setSpecification(specification)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private Process findProcess(ServiceDeployment services) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList().stream().filter(process -> process.getId().equals("weather/dev/web")).findFirst()
        .orElseThrow();
  }

  private void assertFailsBeforeItIsReady(List<String> command, ReadyCheck ready, ServiceDeployment services)
      throws TimeoutException {
    Throwable failure = catchThrowable(() -> apply(command, ready));

    assertThat(failure).isInstanceOf(IllegalStateException.class)
        .hasMessage("workloads.web exited with code 3 before it was ready.");
    assertThat(findProcess(services).getState()).isEqualTo(ProcessState.PROCESS_STATE_EXITED);
    assertThat(findProcess(services).getRestarts()).isZero();
  }

  @Nested
  class Http {

    @ParameterizedTest
    @ValueSource(ints = { 200, 201, 204, 299 })
    void isReadyOnAnyStatusOf2xx(int status, ServiceDeployment services) throws TimeoutException, IOException {
      int port = programs.findFreePort();

      WorkloadStatus attributes = apply(programs.getHttpServer(port, status), new HttpReadyCheck(new Literal<>(
          "http://127.0.0.1:" + port + "/ready")));

      assertThat(attributes.getPid()).isEqualTo(findProcess(services).getPid());
      assertThat(findProcess(services).getState()).isEqualTo(ProcessState.PROCESS_STATE_RUNNING);
    }

    @ParameterizedTest
    @ValueSource(ints = { 301, 404, 500, 503 })
    void isNeverReadyOnAnotherStatus(int status, ServiceDeployment services) throws TimeoutException, IOException {
      int port = programs.findFreePort();

      assertFailsBeforeItIsReady(programs.getHttpServerThatExitsWithCode3(port, status), new HttpReadyCheck(
          new Literal<>("http://127.0.0.1:" + port + "/ready")), services);
    }

    @Test
    void isNeverReadyWhileNothingListens(ServiceDeployment services) throws TimeoutException, IOException {
      assertFailsBeforeItIsReady(EXIT_AFTER_A_SECOND, new HttpReadyCheck(new Literal<>("http://127.0.0.1:"
          + programs.findFreePort())), services);
    }
  }

  @Nested
  class Tcp {

    @Test
    void isReadyOnceTheAddressAcceptsAConnection(ServiceDeployment services) throws TimeoutException, IOException {
      int port = programs.findFreePort();

      WorkloadStatus attributes = apply(programs.getTcpServer(port), new TcpReadyCheck(new Literal<>("127.0.0.1:"
          + port)));

      assertThat(attributes.getPid()).isEqualTo(findProcess(services).getPid());
    }

    @Test
    void isNeverReadyWhileNothingListens(ServiceDeployment services) throws TimeoutException, IOException {
      assertFailsBeforeItIsReady(EXIT_AFTER_A_SECOND, new TcpReadyCheck(new Literal<>("127.0.0.1:" + programs
          .findFreePort())), services);
    }
  }

  @Nested
  class Socket {

    @Test
    void isReadyOnceASocketInItsDataFolderAcceptsAConnection(ProjectFolder project) throws TimeoutException {
      apply(programs.getSocketServer("web.sock"), new SocketReadyCheck(new Literal<>("web.sock")));

      assertThat(project.getDataFolder().resolve("environments/dev/workloads/web/web.sock")).exists();
    }

    @Test
    void readsARelativeSocketInTheFolderOfItsDir(ProjectFolder project) throws TimeoutException, IOException {
      Files.createDirectories(project.getFolder().resolve("run"));
      Workload workload = new Workload("web").setRun("always").setDir("run").setCommand(programs.getSocketServer(
          "web.sock")).setReady(new SocketReadyCheck(new Literal<>("web.sock")));
      WorkloadSpecification specification = new WorkloadType().specify(workload, new FakeKeyReader());

      provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(workload.getAddress())
          .setSpecification(specification)).await(TIMEOUT);

      assertThat(project.getFolder().resolve("run/web.sock")).exists();
    }

    @Test
    void readsAnAbsoluteSocketWhereItIs(ProjectFolder project) throws TimeoutException {
      String path = project.getFolder().resolve("web.sock").toString();

      apply(programs.getSocketServer(path), new SocketReadyCheck(new Literal<>(path)));

      assertThat(project.getFolder().resolve("web.sock")).exists();
    }

    @Test
    void isNeverReadyWhileNothingListens(ServiceDeployment services) throws TimeoutException {
      assertFailsBeforeItIsReady(EXIT_AFTER_A_SECOND, new SocketReadyCheck(new Literal<>("web.sock")), services);
    }
  }

  @Test
  void failsOnAnExitWithCode0BeforeItIsReady() throws IOException {
    Throwable failure = catchThrowable(() -> apply(List.of("/bin/sh", "-c", "exit 0"), new TcpReadyCheck(
        new Literal<>("127.0.0.1:" + programs.findFreePort()))));

    assertThat(failure).isInstanceOf(IllegalStateException.class)
        .hasMessage("workloads.web exited with code 0 before it was ready.");
  }

  @Nested
  class Timeout {

    private final List<String> sleepsAMinute = List.of("/bin/sh", "-c", "sleep 60");

    private WorkloadStatus applyWithin(List<String> command, ReadyCheck ready, String timeout)
        throws TimeoutException {
      Workload workload = new Workload("web").setRun("always").setCommand(command).setReady(ready).setReadyTimeout(
          timeout);
      WorkloadSpecification specification = new WorkloadType().specify(workload, new FakeKeyReader());
      return provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(workload
          .getAddress()).setSpecification(specification)).map(ApplyResponse::getStatus).await(TIMEOUT);
    }

    @Test
    void failsOnceATcpCheckHasNotPassedWithinItsTimeoutAndStopsTheProcess(ServiceDeployment services)
        throws TimeoutException, IOException {
      String address = "127.0.0.1:" + programs.findFreePort();
      long started = System.nanoTime();

      Throwable failure = catchThrowable(() -> applyWithin(sleepsAMinute, new TcpReadyCheck(new Literal<>(address)),
          "1s"));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("workloads.web was not ready after 1s: "
          + address + " did not accept a connection.");
      assertThat(Duration.ofNanos(System.nanoTime() - started)).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(
          30));
      assertThat(findProcess(services).getState()).isNotEqualTo(ProcessState.PROCESS_STATE_RUNNING);
      assertThat(findProcess(services).getRestarts()).isZero();
    }

    @Test
    void failsOnceAnHttpCheckThatNeverAnswers2xxHasNotPassedWithinItsTimeout(ServiceDeployment services)
        throws TimeoutException, IOException {
      int port = programs.findFreePort();

      Throwable failure = catchThrowable(() -> applyWithin(programs.getHttpServer(port, 503), new HttpReadyCheck(
          new Literal<>("http://127.0.0.1:" + port + "/ready")), "3s"));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("workloads.web was not ready after 3s: "
          + "http://127.0.0.1:" + port + "/ready did not return a 2xx status.");
      assertThat(findProcess(services).getState()).isNotEqualTo(ProcessState.PROCESS_STATE_RUNNING);
    }

    @Test
    void namesTheSocketWhereItLooksForIt(ProjectFolder project) {
      Throwable failure = catchThrowable(() -> applyWithin(sleepsAMinute, new SocketReadyCheck(new Literal<>(
          "web.sock")), "500ms"));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("workloads.web was not ready after "
          + "500ms: " + project.getDataFolder().resolve("environments/dev/workloads/web/web.sock")
          + " did not accept a connection.");
    }

    @Test
    void checksOnceWithATimeoutOfZero() throws IOException {
      String address = "127.0.0.1:" + programs.findFreePort();

      Throwable failure = catchThrowable(() -> applyWithin(sleepsAMinute, new TcpReadyCheck(new Literal<>(address)),
          "0s"));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("workloads.web was not ready after 0s: "
          + address + " did not accept a connection.");
    }

    @Test
    void isReadyWhenTheCheckPassesBeforeItsTimeout(ServiceDeployment services) throws TimeoutException, IOException {
      int port = programs.findFreePort();
      List<String> server = programs.getTcpServer(port);
      List<String> startsLate = List.of("/bin/sh", "-c", "sleep 2; exec \"$0\" \"$@\"", server.getFirst());
      List<String> command = new ArrayList<>(startsLate);
      command.addAll(server.subList(1, server.size()));
      long started = System.nanoTime();

      WorkloadStatus attributes = applyWithin(command, new TcpReadyCheck(new Literal<>("127.0.0.1:" + port)), "20s");

      assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(Duration.ofSeconds(2));
      assertThat(attributes.getPid()).isEqualTo(findProcess(services).getPid());
      assertThat(findProcess(services).getState()).isEqualTo(ProcessState.PROCESS_STATE_RUNNING);
    }

    @Test
    void failsOnAnExitBeforeItsTimeoutWithTheExit(ServiceDeployment services) throws TimeoutException, IOException {
      Throwable failure = catchThrowable(() -> applyWithin(EXIT_AFTER_A_SECOND, new TcpReadyCheck(new Literal<>(
          "127.0.0.1:" + programs.findFreePort())), "30s"));

      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage(
          "workloads.web exited with code 3 before it was ready.");
      assertThat(findProcess(services).getRestarts()).isZero();
    }
  }
}
