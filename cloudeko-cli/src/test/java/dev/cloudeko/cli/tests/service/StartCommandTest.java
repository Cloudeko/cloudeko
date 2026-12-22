package dev.cloudeko.cli.tests.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.junit5.VertxExtension;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class StartCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  private String findWeb(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "status", "--env", "dev");
    Matcher web = Pattern.compile("\nweb +(\\w+) +(\\S+) ").matcher(console.output());
    assertThat(web.find()).isTrue();
    return web.group(1) + " " + web.group(2);
  }

  @Test
  void startsAStoppedWorkload(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);
    console.succeed(project, services, "stop", "web", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "start", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Started the workload web.\n");
    assertThat(findWeb(console, project, services)).matches("running \\d+");
  }

  @Test
  void startsNothingThatRuns(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);
    String before = findWeb(console, project, services);

    int exitCode = console.cloudeko(project, services, "start", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(findWeb(console, project, services)).isEqualTo(before);
  }

  @Test
  void startsEveryWorkloadOfTheEnvironmentWithoutAName(Console console, ProjectFolder project,
      ServiceDeployment services) {
    testProject.apply(console, services);
    console.succeed(project, services, "stop", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "start", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Started every workload of dev.\n");
    console.succeed(project, services, "status", "--env", "dev");
    assertThat(console.output()).containsPattern("\nweb +running +\\d+ +0\n").containsPattern(
        "\nclient +succeeded +- +0\n");
  }

  @Test
  void failsOnAWorkloadThatWasNeverApplied(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "start", "web", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The state of the environment dev has no workloads.web. Apply it first.\n");
  }

  @Test
  void failsOnAWorkloadThatCloudekoYamlDoesNotHave(Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "start", "database", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith("The project has no workload database");
  }

  @Test
  void startsNothingOfAnEnvironmentThatWasNeverApplied(Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "start", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Started every workload of dev.\n");
  }
}
