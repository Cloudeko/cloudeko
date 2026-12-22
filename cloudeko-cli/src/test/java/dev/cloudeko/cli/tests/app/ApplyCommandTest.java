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
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class ApplyCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private List<Process> findProcesses(ServiceDeployment services) throws TimeoutException {
    return services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList().stream().filter(process -> process.getId().startsWith("hello/")).toList();
  }

  @Test
  void appliesThePlanItPrints(Console console, ProjectFolder project, ServiceDeployment services)
      throws TimeoutException {
    new TestProject(project, "web").setToken(console, services, "dev");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).startsWith("Planning dev...\n").contains("  + workloads.web\n",
        "Plan for dev: 4 to create\nApplying 4 changes...\n").containsPattern(
            "\nApplied 4 changes in \\d+\\.\\ds\\. The state is at serial 4\\.\n$");
    assertThat(findProcesses(services)).filteredOn(process -> process.getId().equals("hello/dev/web")).extracting(
        Process::getState).containsExactly(ProcessState.PROCESS_STATE_RUNNING);
  }

  @Test
  void printsOnlyAscii(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");

    console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(console.output()).contains("  ok ", "Applied 4 changes").matches("\\p{ASCII}*");
  }

  @Test
  void printsEachResourceWhenItIsApplied(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");

    console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(console.output().lines().filter(line -> line.startsWith("  ok "))
        .map(line -> line.replaceAll("^  ok +(\\S+) +(\\S+) .*$", "$2 $1"))).containsExactlyInAnyOrder(
            "created artifacts.app", "created secrets.token", "created workloads.web", "created workloads.client");
  }

  @Test
  void leavesTheWorkloadsRunningAfterItExits(Console console, ProjectFolder project, ServiceDeployment services)
      throws TimeoutException {
    new TestProject(project, "web").apply(console, services);

    assertThat(findProcesses(services)).extracting(Process::getId).containsExactlyInAnyOrder("hello/dev/web",
        "hello/dev/client");
    assertThat(findProcesses(services)).filteredOn(process -> process.getId().equals("hello/dev/web")).extracting(
        Process::getState).containsExactly(ProcessState.PROCESS_STATE_RUNNING);
  }

  @Test
  void appliesNothingTheSecondTime(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").apply(console, services);

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Planning dev...\nNo changes.\n");
  }

  @Test
  void appliesAChangeOfTheValuesFile(Console console, ProjectFolder project, ServiceDeployment services) {
    TestProject web = new TestProject(project, "web");
    web.apply(console, services);
    project.file("dev.vars.yaml", web.createValues());

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  -/+ workloads.web (env, ready)\n").containsPattern(
        "\n  ok +workloads\\.web +replaced +\\d+\\.\\ds\n").endsWith("The state is at serial 6.\n");
  }

  @Test
  void restartsAWorkloadThatWaitsForAReplacedOne(Console console, ProjectFolder project, ServiceDeployment services)
      throws TimeoutException {
    new TestProject(project, "hello").apply(console, services);
    project.edit("cloudeko.yaml", "echo migrated >", "echo migrated again >");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output().lines().filter(line -> line.startsWith("  ok "))
        .map(line -> line.replaceAll("^  ok +(\\S+) +(\\S+) .*$", "$2 $1"))).containsExactly(
            "replaced workloads.migrate", "restarted workloads.web");
    assertThat(console.output()).containsPattern("\nApplied 2 changes in \\d+\\.\\ds\\. The state is at serial 8\\.\n$");
    assertThat(findProcesses(services)).filteredOn(process -> process.getId().equals("hello/dev/web")).extracting(
        Process::getState).containsExactly(ProcessState.PROCESS_STATE_RUNNING);
  }

  @Test
  void neverPrintsTheValueOfASecret(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").apply(console, services);

    assertThat(console.output()).doesNotContain(TestProject.TOKEN);
    assertThat(console.error()).doesNotContain(TestProject.TOKEN);
  }

  @Test
  void printsWhyAChangeFailedOnce(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");
    project.edit("app/Server.java", "server.start();", "System.exit(3);");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    String failed = console.output().lines().filter(line -> line.startsWith("  failed  workloads.web")).findFirst()
        .orElseThrow();
    String reason = failed.substring(failed.indexOf("s: ") + "s: ".length());
    assertThat(exitCode).isEqualTo(1);
    assertThat(reason).isNotBlank();
    assertThat(console.output() + console.error()).containsOnlyOnce(reason);
  }

  @Test
  void printsWhyThePlanFailedOnce(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.output()).isEqualTo("Planning dev...\n");
    assertThat(console.error().lines()).singleElement().asString().startsWith("failed: ").contains("token");
  }

  @Test
  void printsAnErrorOutsideAPlanOnceWithoutFailed(Console console, ProjectFolder project,
      ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "staging");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.output()).isEmpty();
    assertThat(console.error().lines()).singleElement().asString().doesNotStartWith("failed: ").contains(
        "staging");
  }

  @Test
  void failsOnABrokenConfigWithItsFileLineAndColumn(Console console, ProjectFolder project,
      ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");
    project.edit("cloudeko.yaml", "run: always", "run: forever");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith(project.getFolder().resolve("cloudeko.yaml") + ":").contains(
        "workloads.web.run");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsWhenTheSupervisorDoesNotAnswer(Console console, ProjectFolder project, ServiceDeployment services)
      throws TimeoutException {
    new TestProject(project, "web").setToken(console, services, "dev");

    int exitCode = console.cloudeko(console.options(project, services).setSupervisorSocket(project.getFolder()
        .resolve("nothing.sock").toString()), "apply", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.output()).contains("  failed  workloads.web");
    assertThat(console.output() + console.error()).containsOnlyOnce("nothing.sock");
    assertThat(findProcesses(services)).isEmpty();
  }

  @Test
  void refusesAnImmutableEnvironmentInTheProjectFolder(Console console, ProjectFolder project,
      ServiceDeployment services) {
    TestProject web = new TestProject(project, "web").addEnvironment("production", "immutable");
    web.setToken(console, services, "production");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "production");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("failed: The environment production is immutable, and runs only from a "
        + "bundle, not "
        + "from the project folder " + project.getFolder() + ". Make one with cloudeko build, then apply it.\n");
  }

  @Test
  void failsOnAnEnvironmentItDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "apply", "--env", "staging");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("staging");
  }
}
