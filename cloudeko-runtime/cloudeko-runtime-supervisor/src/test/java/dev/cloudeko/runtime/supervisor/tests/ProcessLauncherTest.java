package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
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
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ProcessLauncherTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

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

  private Workload createTask(String script) {
    return new Workload("migrate").setRun("once").setCommand(List.of("sh", "-c", script));
  }

  private WorkloadStatus apply(Workload workload) throws TimeoutException {
    WorkloadSpecification specification = new WorkloadType().specify(workload, new FakeKeyReader());
    return provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(workload.getAddress())
        .setSpecification(specification)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private Process findProcess(ServiceDeployment services, String id) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList().stream().filter(process -> process.getId().equals(id)).findFirst().orElseThrow();
  }

  private void writeProgram(ProjectFolder project, String path, String script) {
    project.file(path, "#!/bin/sh\n" + script + "\n");
    project.getFolder().resolve(path).toFile().setExecutable(true);
  }

  @Test
  void givesAProcessItsDataFolderEnvironmentPathAndEnv(ProjectFolder project) throws TimeoutException, IOException {
    String bin = project.getFolder().resolve("bin").toString();

    apply(createTask("printf '%s\\n' \"$DATA_DIR\" \"$CLOUDEKO_ENVIRONMENT\" \"$PATH\" \"$GREETING\" > env.txt")
        .setPath(List.of(bin, "/opt/tools/bin"))
        .setEnv("GREETING", "hi"));

    assertThat(Files.readAllLines(project.getDataFolder().resolve("environments/dev/workloads/migrate/env.txt")))
        .containsExactly(
            project.getDataFolder() + "/environments/dev/workloads/migrate", "dev",
            bin + ":/opt/tools/bin:" + System.getenv("PATH"), "hi");
  }

  @Test
  void letsItsEnvReplaceAVariableOfTheSupervisor(ProjectFolder project) throws TimeoutException {
    apply(createTask("printf '%s' \"$HOME\" > home.txt").setEnv("HOME", "/home/elsewhere"));

    assertThat(project.getDataFolder().resolve("environments/dev/workloads/migrate/home.txt")).hasContent("/home/elsewhere");
  }

  @Test
  void runsInItsDataFolderAndCreatesIt(ProjectFolder project) throws TimeoutException {
    apply(createTask("pwd > pwd.txt"));

    assertThat(project.getDataFolder().resolve("environments/dev/workloads/migrate/pwd.txt")).hasContent(project.getDataFolder()
        + "/environments/dev/workloads/migrate");
  }

  @Test
  void runsInTheFolderOfItsDirAndStillCreatesItsDataFolder(ProjectFolder project) throws TimeoutException,
      IOException {
    Files.createDirectories(project.getFolder().resolve("app"));

    apply(createTask("pwd > pwd.txt").setDir("app"));

    assertThat(project.getFolder().resolve("app/pwd.txt")).hasContent(project.getFolder() + "/app");
    assertThat(project.getDataFolder().resolve("environments/dev/workloads/migrate")).isDirectory();
  }

  @Test
  void findsAProgramInItsPathBeforeThePathOfTheSupervisor(ProjectFolder project) throws TimeoutException {
    writeProgram(project, "bin/sh", "echo mine > \"$DATA_DIR/program.txt\"");

    apply(createTask("echo theirs > program.txt").setPath(List.of(project.getFolder().resolve("bin").toString())));

    assertThat(project.getDataFolder().resolve("environments/dev/workloads/migrate/program.txt")).hasContent("mine");
  }

  @Test
  void findsAProgramInThePathOfTheSupervisorWithoutAPath(ProjectFolder project) throws TimeoutException {
    apply(createTask("echo found > program.txt"));

    assertThat(project.getDataFolder().resolve("environments/dev/workloads/migrate/program.txt")).hasContent("found");
  }

  @Test
  void skipsAFileInItsPathThatIsNotExecutable(ProjectFolder project) {
    project.file("bin/greet", "#!/bin/sh\n");
    String bin = project.getFolder().resolve("bin").toString();

    Throwable failure = catchThrowable(() -> apply(new Workload("migrate").setRun("once").setCommand(List.of("greet"))
        .setPath(List.of(bin))));

    assertThat(failure).isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("workloads.migrate cannot start: The program greet is in none of the folders " + bin
            + ":");
  }

  @Test
  void failsOnAProgramThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> apply(new Workload("migrate").setRun("once").setCommand(List.of(
        "/no/such/program"))));

    assertThat(failure).isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("workloads.migrate cannot start: ");
  }

  @Test
  void runsAOnceUnderItsApplicationAndName(ProjectFolder project, ServiceDeployment services)
      throws TimeoutException {
    WorkloadStatus attributes = apply(createTask("true"));

    assertThat(attributes.toJson()).isEqualTo(new JsonObject().put("data", project.getDataFolder()
        + "/environments/dev/workloads/migrate").put("runtime", project.getRuntimeFolder() + "/dev/migrate").put("stop",
            "10s")
        .put("exit", 0));
    assertThat(findProcess(services, "weather/dev/migrate").getExitCode()).isZero();
  }

  @Test
  void failsOnAOnceThatExitsWithAnotherCodeAndNeverStartsItAgain(ServiceDeployment services)
      throws TimeoutException {
    Throwable failure = catchThrowable(() -> apply(createTask("exit 3")));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("workloads.migrate exited with code 3.");
    assertThat(findProcess(services, "weather/dev/migrate").getState()).isEqualTo(ProcessState.PROCESS_STATE_EXITED);
    assertThat(findProcess(services, "weather/dev/migrate").getExitCode()).isEqualTo(3);
    assertThat(findProcess(services, "weather/dev/migrate").getRestarts()).isZero();
  }

  @Test
  void keepsTheStopOfAnAlwaysWithItsPid(ServiceDeployment services) throws TimeoutException, IOException {
    int port = programs.findFreePort();

    WorkloadStatus attributes = apply(new Workload("web").setRun("always").setCommand(programs.getTcpServer(port))
        .setReady(new TcpReadyCheck(new Literal<>("127.0.0.1:" + port))).setStop("2s"));

    assertThat(attributes.getStop()).isEqualTo("2s");
    assertThat(attributes.getExit()).isNull();
    assertThat(attributes.getPid()).isEqualTo(findProcess(services, "weather/dev/web").getPid());
  }
}
