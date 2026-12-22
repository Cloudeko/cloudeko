package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProvider;
import dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProviderFactory;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(VertxExtension.class)
class SupervisorWorkloadProviderTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final ResourceAddress WEB = new ResourceAddress("workloads.web");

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

  private WorkloadSpecification specifyServer(List<String> command, int port, String stop) {
    return new WorkloadType().specify(new Workload("web").setRun("always").setCommand(command).setReady(
        new TcpReadyCheck(new Literal<>("127.0.0.1:" + port))).setStop(stop), new FakeKeyReader());
  }

  private WorkloadStatus apply(ResourceAddress address, WorkloadSpecification specification) throws TimeoutException {
    return provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(address)
        .setSpecification(specification)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private WorkloadStatus applyServer(String stop) throws TimeoutException, IOException {
    int port = programs.findFreePort();
    return apply(WEB, specifyServer(programs.getTcpServer(port), port, stop));
  }

  private PlanResponse<WorkloadStatus> plan(WorkloadStatus prior, Set<String> changedKeys) throws TimeoutException {
    return provider.plan(new PlanRequest<WorkloadSpecification, WorkloadStatus>().setAddress(WEB).setPrior(prior)
        .setSpecification(specifyServer(List.of("/bin/server"), 8080, "10s")).setChangedKeys(changedKeys)).await(
            TIMEOUT);
  }

  private void delete(ResourceAddress address, WorkloadStatus prior, Duration timeout) throws TimeoutException {
    provider.delete(new DeleteRequest<WorkloadStatus>().setAddress(address).setPrior(prior)).await(timeout);
  }

  private void destroy(ResourceAddress address, WorkloadStatus prior) throws TimeoutException {
    provider.delete(new DeleteRequest<WorkloadStatus>().setAddress(address).setPrior(prior).setDestroyed(true)).await(
        TIMEOUT);
  }

  private List<Process> listProcesses(ServiceDeployment services) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList();
  }

  @Test
  void hasTheTypeOfTheSectionWorkloads() {
    assertThat(provider.getType().getSection()).isEqualTo("workloads");
  }

  @Nested
  class Plan {

    @Test
    void plansTheCreationOfANewWorkloadWithItsDataAndRuntimeFolders(ProjectFolder project) throws TimeoutException {
      PlanResponse<WorkloadStatus> change = plan(null, Set.of());

      assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(change.getStatus().toJson()).isEqualTo(new JsonObject().put("data", project.getDataFolder()
          + "/environments/dev/workloads/web").put("runtime", project.getRuntimeFolder() + "/dev/web"));
    }

    @Test
    void plansNoChangeAndKeepsItsAttributesWhenNoKeyChanged(ProjectFolder project) throws TimeoutException {
      WorkloadStatus prior = new WorkloadStatus().setData(project.getDataFolder() + "/environments/dev/workloads/web")
          .setPid(7L)
          .setStop("10s");

      PlanResponse<WorkloadStatus> change = plan(prior, Set.of());

      assertThat(change.getAction()).isNull();
      assertThat(change.getStatus().toJson()).isEqualTo(prior.toJson());
    }

    @Test
    void plansAReplacementWithoutTheOldPidOnAnyChangedKey(ProjectFolder project) throws TimeoutException {
      WorkloadStatus prior = new WorkloadStatus().setData(project.getDataFolder() + "/environments/dev/workloads/web")
          .setPid(7L)
          .setStop("10s");

      PlanResponse<WorkloadStatus> change = plan(prior, Set.of("env"));

      assertThat(change.getAction()).isEqualTo(ChangeAction.REPLACE);
      assertThat(change.getStatus().toJson()).isEqualTo(new JsonObject().put("data", project.getDataFolder()
          + "/environments/dev/workloads/web").put("runtime", project.getRuntimeFolder() + "/dev/web"));
    }

    @Test
    void failsOnAReadySocketWhosePathIsLongerThanTheLimit() {
      String socket = "/tmp/" + "s".repeat(97) + ".sock";
      WorkloadSpecification keys = new WorkloadType().specify(new Workload("web").setRun("always").setCommand(List.of(
          "/bin/server")).setReady(new SocketReadyCheck(new Literal<>(socket))), new FakeKeyReader());

      Throwable failure = catchThrowable(() -> provider.plan(new PlanRequest<WorkloadSpecification, WorkloadStatus>()
          .setAddress(WEB).setSpecification(keys).setChangedKeys(Set.of())).await(TIMEOUT));

      assertThat(failure).isInstanceOf(IllegalArgumentException.class).hasMessage("workloads.web has a ready socket "
          + "that cannot be opened. The socket path " + socket + " is 107 bytes long, and a Unix domain socket path "
          + "can be at most 106 bytes.");
    }

    @Test
    void startsNoProcessForAReadySocketWhosePathIsLongerThanTheLimit(ServiceDeployment services)
        throws TimeoutException {
      String socket = "/tmp/" + "s".repeat(97) + ".sock";
      WorkloadSpecification keys = new WorkloadType().specify(new Workload("web").setRun("always").setCommand(List.of(
          "/bin/server")).setReady(new SocketReadyCheck(new Literal<>(socket))), new FakeKeyReader());

      Throwable failure = catchThrowable(() -> apply(WEB, keys));

      assertThat(failure).isInstanceOf(IllegalArgumentException.class).hasMessage("workloads.web has a ready socket "
          + "that cannot be opened. The socket path " + socket + " is 107 bytes long, and a Unix domain socket path "
          + "can be at most 106 bytes.");
      assertThat(listProcesses(services)).isEmpty();
    }

    @Test
    void plansAReadySocketWhosePathHasTheLimitLength() throws TimeoutException {
      String socket = "/tmp/" + "s".repeat(96) + ".sock";
      WorkloadSpecification keys = new WorkloadType().specify(new Workload("web").setRun("always").setCommand(List.of(
          "/bin/server")).setReady(new SocketReadyCheck(new Literal<>(socket))), new FakeKeyReader());

      PlanResponse<WorkloadStatus> change = provider.plan(new PlanRequest<WorkloadSpecification, WorkloadStatus>()
          .setAddress(WEB).setSpecification(keys).setChangedKeys(Set.of())).await(TIMEOUT);

      assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    }
  }

  @Nested
  class Environments {

    @Test
    void runsTheSameWorkloadOfTwoEnvironmentsAsTwoProcesses(Vertx vertx, ProjectFolder project,
        ServiceDeployment services) throws TimeoutException, IOException {
      SupervisorWorkloadProvider staging = new SupervisorWorkloadProviderFactory().create(vertx, new ProviderOptions()
          .setSupervisorSocket(services.getSupervisorSocket())
          .setProjectFolder(project.getFolder().toString())
          .setDataFolder(project.getDataFolder().toString())
          .setEnvironmentFolder(project.getDataFolder() + "/environments/staging")
          .setRuntimeFolder(project.getRuntimeFolder().toString())
          .setApplication("weather")
          .setEnvironment("staging"));
      int port = programs.findFreePort();
      WorkloadStatus dev = applyServer("10s");

      WorkloadStatus other = staging.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(WEB)
          .setSpecification(specifyServer(programs.getTcpServer(port), port, "10s"))).map(ApplyResponse::getStatus)
          .await(TIMEOUT);

      assertThat(listProcesses(services)).extracting(Process::getId).containsExactlyInAnyOrder("weather/dev/web",
          "weather/staging/web");
      assertThat(other.getData()).isEqualTo(project.getDataFolder() + "/environments/staging/workloads/web");
      assertThat(dev.getData()).isEqualTo(project.getDataFolder() + "/environments/dev/workloads/web");
      assertThat(Path.of(other.getRuntime())).isEqualTo(project.getRuntimeFolder().resolve("staging/web")).isDirectory();
      assertThat(Path.of(dev.getRuntime())).isEqualTo(project.getRuntimeFolder().resolve("dev/web")).isDirectory();
    }
  }

  @Nested
  class RuntimeFolder {

    @Test
    void createsTheRuntimeFolderBeforeTheProcessStarts(ProjectFolder project) throws TimeoutException {
      Path run = project.getRuntimeFolder().resolve("dev/migrate");
      ResourceAddress address = new ResourceAddress("workloads.migrate");

      WorkloadStatus status = apply(address, new WorkloadType().specify(new Workload("migrate").setRun("once")
          .setCommand(List.of("/bin/sh", "-c", "echo started > " + run + "/started.txt")), new FakeKeyReader()));

      assertThat(status.getRuntime()).isEqualTo(run.toString());
      assertThat(run.resolve("started.txt")).hasContent("started");
    }

    @Test
    void opensTheReadySocketOfAWorkloadInItsRuntimeFolder(ProjectFolder project) throws TimeoutException {
      String socket = project.getRuntimeFolder() + "/dev/web/web.sock";

      WorkloadStatus status = apply(WEB, new WorkloadType().specify(new Workload("web").setRun("always").setCommand(
          programs.getSocketServer(socket)).setReady(new SocketReadyCheck(new Literal<>(socket))),
          new FakeKeyReader()));

      assertThat(Path.of(status.getRuntime(), "web.sock")).exists();
    }

    @Test
    void runsAWorkloadWithAReadySocketInTheRuntimeFolderOfALongProjectPath(Vertx vertx, ProjectFolder project,
        ServiceDeployment services) throws TimeoutException, IOException {
      Path folder = Files.createDirectories(project.getFolder().resolve("p".repeat(100)));
      SupervisorWorkloadProvider deep = new SupervisorWorkloadProviderFactory().create(vertx, new ProviderOptions()
          .setSupervisorSocket(services.getSupervisorSocket())
          .setProjectFolder(folder.toString())
          .setDataFolder(folder.resolve(".cloudeko").toString())
          .setEnvironmentFolder(folder.resolve(".cloudeko/environments/dev").toString())
          .setRuntimeFolder(project.getRuntimeFolder().toString())
          .setApplication("weather")
          .setEnvironment("dev"));
      String socket = project.getRuntimeFolder() + "/dev/web/web.sock";

      WorkloadStatus status = deep.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(WEB)
          .setSpecification(new WorkloadType().specify(new Workload("web").setRun("always").setCommand(programs
              .getSocketServer(socket)).setReady(new SocketReadyCheck(new Literal<>(socket))),
              new FakeKeyReader())))
          .map(ApplyResponse::getStatus).await(TIMEOUT);

      assertThat((status.getData() + "/web.sock").length()).isGreaterThan(106);
      assertThat(listProcesses(services)).extracting(Process::getId).containsExactly("weather/dev/web");
      assertThat(Path.of(socket)).exists();
    }

    @Test
    void removesTheRuntimeFolderWhenTheWorkloadIsDeletedAndKeepsItsData(ProjectFolder project) throws TimeoutException,
        IOException {
      WorkloadStatus prior = applyServer("10s");
      Files.writeString(Path.of(prior.getRuntime(), "web.pid"), "7");

      delete(WEB, prior, TIMEOUT);

      assertThat(Path.of(prior.getRuntime())).doesNotExist();
      assertThat(project.getRuntimeFolder().resolve("dev")).doesNotExist();
      assertThat(Path.of(prior.getData())).isDirectory();
    }

    @Test
    void removesTheRuntimeFolderWhenTheWorkloadIsDestroyed(ProjectFolder project) throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      Files.writeString(Path.of(prior.getRuntime(), "web.pid"), "7");

      destroy(WEB, prior);

      assertThat(Path.of(prior.getRuntime())).doesNotExist();
      assertThat(project.getRuntimeFolder().resolve("dev")).doesNotExist();
      assertThat(project.getRuntimeFolder()).isDirectory();
    }

    @Test
    void keepsTheRuntimeFolderOfAnotherWorkload(ProjectFolder project) throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      Path other = Files.createDirectories(project.getRuntimeFolder().resolve("dev/api"));
      Files.writeString(other.resolve("api.pid"), "8");

      delete(WEB, prior, TIMEOUT);

      assertThat(Path.of(prior.getRuntime())).doesNotExist();
      assertThat(other.resolve("api.pid")).hasContent("8");
    }

    @Test
    void deletesAWorkloadWhoseRuntimeFolderIsGone(ServiceDeployment services) throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      delete(WEB, prior, TIMEOUT);

      delete(WEB, prior, TIMEOUT);

      assertThat(listProcesses(services)).isEmpty();
    }
  }

  @Nested
  class Delete {

    @Test
    void stopsAndForgetsARunningWorkload(ServiceDeployment services) throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");

      delete(WEB, prior, TIMEOUT);

      assertThat(listProcesses(services)).isEmpty();
      assertThat(ProcessHandle.of(prior.getPid())).isEmpty();
    }

    @Test
    void deletesAWorkloadThatIsAlreadyGone(ServiceDeployment services) throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      delete(WEB, prior, TIMEOUT);

      delete(WEB, prior, TIMEOUT);

      assertThat(listProcesses(services)).isEmpty();
    }

    @Test
    void deletesAOnceThatExited(ServiceDeployment services) throws TimeoutException {
      ResourceAddress address = new ResourceAddress("workloads.migrate");
      WorkloadStatus prior = apply(address, new WorkloadType().specify(new Workload("migrate").setRun("once")
          .setCommand(List.of("/bin/sh", "-c", "true")), new FakeKeyReader()));

      delete(address, prior, TIMEOUT);

      assertThat(listProcesses(services)).isEmpty();
    }

    @Test
    void stopsAProcessQuicklyWithALongStopWhenItEndsOnTerm(ServiceDeployment services) throws TimeoutException,
        IOException {
      WorkloadStatus prior = applyServer("1m");

      delete(WEB, prior, Duration.ofSeconds(10));

      assertThat(listProcesses(services)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        500ms | 500
        1s    | 1000
        """)
    void killsAProcessThatIgnoresTermOnceItsStopPassed(String stop, long stopMilliseconds,
        ServiceDeployment services) throws TimeoutException, IOException {
      int port = programs.findFreePort();
      List<String> command = Stream.concat(Stream.of("/bin/sh", "-c", "trap '' TERM; exec \"$0\" \"$@\""), programs
          .getTcpServer(port).stream()).toList();
      WorkloadStatus prior = apply(WEB, specifyServer(command, port, stop));
      long start = System.nanoTime();

      delete(WEB, prior, Duration.ofSeconds(8));

      assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(
          stopMilliseconds));
      assertThat(listProcesses(services)).isEmpty();
    }
  }

  @Nested
  class Destroy {

    @Test
    void keepsTheDataFolderOfAWorkloadThatIsOnlyDeleted(ProjectFolder project) throws TimeoutException,
        IOException {
      WorkloadStatus prior = applyServer("10s");
      Files.writeString(Path.of(prior.getData(), "kept.txt"), "kept");

      delete(WEB, prior, TIMEOUT);

      assertThat(project.getDataFolder().resolve("environments/dev/workloads/web/kept.txt")).hasContent("kept");
    }

    @Test
    void stopsADestroyedWorkloadAndDeletesItsDataFolder(ProjectFolder project, ServiceDeployment services)
        throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      Files.createDirectories(Path.of(prior.getData(), "nested"));
      Files.writeString(Path.of(prior.getData(), "nested/file.txt"), "data");

      destroy(WEB, prior);

      assertThat(listProcesses(services)).isEmpty();
      assertThat(project.getDataFolder().resolve("workloads")).doesNotExist();
    }

    @Test
    void keepsTheDataFolderOfAnotherWorkload(ProjectFolder project) throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      Path other = Files.createDirectories(project.getDataFolder().resolve("environments/dev/workloads/api"));
      Files.writeString(other.resolve("file.txt"), "api");

      destroy(WEB, prior);

      assertThat(project.getDataFolder().resolve("environments/dev/workloads/web")).doesNotExist();
      assertThat(other.resolve("file.txt")).hasContent("api");
    }

    @Test
    void destroysAWorkloadWhoseDataFolderIsGone(ProjectFolder project, ServiceDeployment services)
        throws TimeoutException, IOException {
      WorkloadStatus prior = applyServer("10s");
      destroy(WEB, prior);

      destroy(WEB, prior);

      assertThat(listProcesses(services)).isEmpty();
      assertThat(project.getDataFolder().resolve("workloads")).doesNotExist();
    }

    @Test
    void keepsTheProjectFolderThatAWorkloadRanIn(ProjectFolder project) throws TimeoutException, IOException {
      int port = programs.findFreePort();
      Files.createDirectories(project.getFolder().resolve("web"));
      WorkloadStatus prior = apply(WEB, new WorkloadType().specify(new Workload("web").setRun("always").setDir("web")
          .setCommand(programs.getTcpServer(port)).setReady(new TcpReadyCheck(new Literal<>("127.0.0.1:" + port)))
          .setStop("10s"), new FakeKeyReader()));

      destroy(WEB, prior);

      assertThat(project.getFolder().resolve("web")).isDirectory();
    }
  }
}
