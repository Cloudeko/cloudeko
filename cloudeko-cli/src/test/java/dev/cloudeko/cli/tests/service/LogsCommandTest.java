package dev.cloudeko.cli.tests.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.junit5.VertxExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class LogsCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
    project.edit("cloudeko.yaml", "echo calling $WEB_URL",
        "echo calling $WEB_URL; sleep 0.2; echo oops >&2; sleep 0.2; echo done");
  }

  @Test
  void printsWhatAWorkloadWrote(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).startsWith("listening on ");
  }

  @Test
  void printsBothStreamsOfAWorkloadThatExited(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).matches("calling http://127\\.0\\.0\\.1:\\d+\noops\ndone\n");
  }

  @Test
  void printsOnlyTheStandardOutput(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--stdout", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).matches("calling http://127\\.0\\.0\\.1:\\d+\ndone\n");
  }

  @Test
  void printsOnlyTheStandardError(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--stderr", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("oops\n");
  }

  @Test
  void printsNothingOfAStreamTheWorkloadDidNotWriteTo(Console console, ProjectFolder project,
      ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "web", "--stderr", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsWithTwoOnStandardOutputAndStandardErrorTogether(Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "logs", "client", "--stdout", "--stderr", "--env", "dev");

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).contains("--stdout", "--stderr");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void printsOnlyTheLastLinesItIsAskedFor(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--lines", "2", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("oops\ndone\n");
  }

  @Test
  void printsOnlyTheLastLinesOfOneStream(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--stdout", "-n", "1", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("done\n");
  }

  @Test
  void printsNothingWithZeroLines(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "web", "--lines", "0", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEmpty();
  }

  @Test
  void followsAWorkloadThatExitedAfterItsLastLines(Console console, ProjectFolder project,
      ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--follow", "--lines", "2", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("oops\ndone\n");
  }

  @Test
  void followsOnlyWhatComesNextWithoutLines(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "-f", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEmpty();
  }

  @Test
  void followsOneStreamOnly(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--follow", "--stderr", "--lines", "5",
        "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("oops\n");
  }

  @Test
  void failsOnANegativeNumberOfLines(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "logs", "client", "--lines", "-1", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The number of last lines must be 0 or more, and is -1.\n");
  }

  @Test
  void failsOnAWorkloadThatHasNotRun(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "logs", "web", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("workloads.web has no logs, as it has not run.\n");
  }

  @Test
  void failsToFollowAWorkloadThatHasNotRun(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "logs", "web", "--follow", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("workloads.web has no logs, as it has not run.\n");
  }

  @Test
  void failsOnAWorkloadThatCloudekoYamlDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "logs", "database", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith("The project has no workload database");
  }
}
