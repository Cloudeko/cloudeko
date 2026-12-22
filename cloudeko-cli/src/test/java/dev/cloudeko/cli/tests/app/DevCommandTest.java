package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.io.PipedOutputStream;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class DevCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private TestProject web;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    web = new TestProject(project, "web").addEnvironment("production", "immutable");
  }

  private CompletableFuture<Integer> startDev(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, TimeoutException {
    CompletableFuture<Integer> exitCode = CompletableFuture.supplyAsync(() -> console.cloudeko(project, services,
        "dev"));
    console.awaitOutput("s. The state is at serial 4.\n", TIMEOUT);
    return exitCode;
  }

  private int stop(PipedOutputStream input, CompletableFuture<Integer> exitCode) throws IOException,
      InterruptedException, ExecutionException, TimeoutException {
    input.close();
    return exitCode.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
  }

  private List<Process> findProcesses(ServiceDeployment services) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList().stream().filter(process -> process.getId().startsWith("hello/")).toList();
  }

  private long findWebPid(ServiceDeployment services) throws TimeoutException {
    return findProcesses(services).stream().filter(process -> process.getId().equals("hello/dev/web")).findFirst()
        .orElseThrow().getPid();
  }

  @Test
  void stopsAndRemovesEveryWorkloadWhenTheStandardInputEnds(Console console, ProjectFolder project,
      ServiceDeployment services) throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);
    console.awaitOutput("web    | listening on ", TIMEOUT);
    long pid = findWebPid(services);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(findProcesses(services)).isEmpty();
    assertThat(ProcessHandle.of(pid)).isEmpty();
    assertThat(project.state("dev").getJsonObject("resources").fieldNames()).containsExactlyInAnyOrder("artifacts.app",
        "secrets.token", "workloads.web", "workloads.client");
  }

  @Test
  void removesTheWorkloadsThatAnEarlierRunLeftRunningAndStartsThemAgain(Console console, ProjectFolder project,
      ServiceDeployment services) throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.apply(console, services);
    long earlier = findWebPid(services);
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = CompletableFuture.supplyAsync(() -> console.cloudeko(project, services,
        "dev"));
    console.awaitOutput("web    | listening on ", TIMEOUT);
    long pid = findWebPid(services);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(pid).isNotEqualTo(earlier);
    assertThat(ProcessHandle.of(earlier)).isEmpty();
    assertThat(console.output()).contains("  + workloads.web\n", "  + workloads.client\n",
        "Plan for dev: 2 to create\n").doesNotContain("No changes.", "artifacts.app", "secrets.token");
  }

  @Test
  void startsAWorkloadThatAnEarlierRunLeftExited(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.apply(console, services);
    services.getSupervisor().stopProcess(StopProcessRequest.newBuilder().setId("hello/dev/web").setTimeout(
        com.google.protobuf.Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = CompletableFuture.supplyAsync(() -> console.cloudeko(project, services,
        "dev"));
    console.awaitOutput("web    | listening on ", TIMEOUT);

    assertThat(findProcesses(services)).filteredOn(process -> process.getId().equals("hello/dev/web")).extracting(
        Process::getState).containsExactly(ProcessState.PROCESS_STATE_RUNNING);
    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.output()).contains("  + workloads.web\n").doesNotContain("No changes.");
  }

  @Test
  void appliesEachChangeOfAPathArtifactAndPrintsTheLogs(Console console, ProjectFolder project,
      ServiceDeployment services) throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);
    console.awaitOutput("web    | listening on ", TIMEOUT);

    project.edit("app/Server.java", "listening on", "serving on");
    console.awaitOutput("  ok      workloads.web ", TIMEOUT);
    console.awaitOutput("web    | serving on ", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.output()).contains("  ~ artifacts.app\n", "  -/+ workloads.web (artifacts.app)\n")
        .containsOnlyOnce("client | calling ").containsOnlyOnce("web    | listening on ").doesNotContain("The logs",
            "reading them again");
  }

  @Test
  void printsEachLogLineOnceAcrossAReloadOfTheProjectFiles(Console console, ProjectFolder project,
      ServiceDeployment services) throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);
    console.awaitOutput("client | calling ", TIMEOUT);

    project.append("cloudeko.yaml", "# read again\n");
    console.awaitOutput("Applied 0 changes in ", TIMEOUT);
    project.edit("app/Server.java", "listening on", "serving on");
    console.awaitOutput("web    | serving on ", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.output()).containsOnlyOnce("client | calling ").containsOnlyOnce("web    | listening on ")
        .doesNotContain("Exception");
  }

  @Test
  void printsThatItWatchesAfterTheFirstApplyAndBeforeTheLogs(Console console, ProjectFolder project,
      ServiceDeployment services) throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);
    console.awaitOutput("web    | listening on ", TIMEOUT);
    console.awaitOutput("client | ", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    String output = console.output();
    assertThat(output).containsOnlyOnce("Watching for changes. Ctrl+C stops every workload.\n\n");
    assertThat(output.indexOf("Watching for changes.")).isGreaterThan(output.indexOf("Applied 4 changes in "))
        .isLessThan(output.indexOf("web    | ")).isLessThan(output.indexOf("client | "));
  }

  @Test
  void printsEachPlanAndApplyAsTheyRun(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.output()).startsWith("Planning dev...\n").contains("  + workloads.web\n",
        "Plan for dev: 4 to create\nApplying 4 changes...\n").containsPattern(
            "\n  ok +workloads\\.client +created +\\d+\\.\\ds\n")
        .doesNotContain("\u001B[")
        .matches("\\p{ASCII}*");
  }

  @Test
  void readsCloudekoYamlAgainWhenItChanges(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);

    project.edit("cloudeko.yaml", "echo calling $WEB_URL", "echo phoning $WEB_URL");
    console.awaitOutput("client | phoning ", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.output()).contains("The project files changed: reading them again.\n",
        "  -/+ workloads.client (command)\n", "  ok      workloads.client ");
  }

  @Test
  void readsTheValuesFileAgainWhenItChanges(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);

    project.file("dev.vars.yaml", web.createValues());
    console.awaitOutput("s. The state is at serial 6.\n", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.output()).contains("The project files changed: reading them again.\n",
        "  -/+ workloads.web (env, ready)\n").containsPattern("\n  ok +workloads\\.web +replaced +\\d+\\.\\ds\n");
  }

  @Test
  void printsAProjectThatCannotBeReadAndWaitsForTheNextChange(Console console, ProjectFolder project,
      ServiceDeployment services) throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);

    project.edit("cloudeko.yaml", "run: always", "run: forever");
    console.awaitOutput("The project is not applied. Change its files to try again.\n", TIMEOUT);
    project.edit("cloudeko.yaml", "run: forever", "run: always");
    console.awaitOutput("No changes.\n", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    assertThat(console.error()).startsWith(project.getFolder().resolve("cloudeko.yaml") + ":").contains(
        "workloads.web.run");
  }

  @Test
  void printsWhyAnApplyOfAChangedFileFailed(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);

    project.edit("app/Server.java", "server.start();", "System.exit(3);");
    console.awaitOutput("  failed  workloads.web", TIMEOUT);

    assertThat(stop(input, exitCode)).isZero();
    String failed = console.output().lines().filter(line -> line.startsWith("  failed  workloads.web")).findFirst()
        .orElseThrow();
    assertThat(console.output()).contains("  -/+ workloads.web (artifacts.app)\n");
    assertThat(console.output() + console.error()).containsOnlyOnce(failed.substring(failed.indexOf("s: ")
        + "s: ".length()));
  }

  @Test
  void failsWhenTheFirstApplyFailsAndPrintsWhyOnce(Console console, ProjectFolder project,
      ServiceDeployment services) {
    web.setToken(console, services, "dev");
    project.edit("app/Server.java", "server.start();", "System.exit(3);");
    console.input("");

    int exitCode = console.cloudeko(project, services, "dev");

    String failed = console.output().lines().filter(line -> line.startsWith("  failed  workloads.web")).findFirst()
        .orElseThrow();
    String reason = failed.substring(failed.indexOf("s: ") + "s: ".length());
    assertThat(exitCode).isEqualTo(1);
    assertThat(reason).isNotBlank();
    assertThat(console.output() + console.error()).containsOnlyOnce(reason);
  }

  @Test
  void failsWhenTheFirstPlanFailsAndPrintsWhyOnce(Console console, ProjectFolder project,
      ServiceDeployment services) {
    console.input("");

    int exitCode = console.cloudeko(project, services, "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.output()).isEqualTo("Planning dev...\n");
    assertThat(console.error().lines()).singleElement().asString().startsWith("failed: ").contains("token");
  }

  @Test
  void endsWhenTheStandardInputEnds(Console console, ProjectFolder project, ServiceDeployment services)
      throws InterruptedException, IOException, ExecutionException, TimeoutException {
    web.setToken(console, services, "dev");
    PipedOutputStream input = console.pipeInput();
    CompletableFuture<Integer> exitCode = startDev(console, project, services);

    int code = stop(input, exitCode);

    assertThat(code).isZero();
    assertThat(console.output()).doesNotContain("reading them again");
    assertThat(console.error()).isEmpty();
  }

  @Test
  void failsOnAProjectThatCannotBeReadAtTheStart(Console console, ProjectFolder project,
      ServiceDeployment services) {
    project.edit("cloudeko.yaml", "run: always", "run: forever");
    console.input("");

    int exitCode = console.cloudeko(project, services, "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("workloads.web.run");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void refusesAnImmutableEnvironment(Console console, ProjectFolder project, ServiceDeployment services) {
    console.input("");

    int exitCode = console.cloudeko(project, services, "dev", "--env", "production");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The environment production is immutable, and cloudeko dev runs only a "
        + "live one.\n");
  }
}
