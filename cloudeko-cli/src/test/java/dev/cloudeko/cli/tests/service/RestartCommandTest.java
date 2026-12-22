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
class RestartCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  private String findPid(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "status", "--env", "dev");
    Matcher web = Pattern.compile("\nweb +running +(\\d+) ").matcher(console.output());
    assertThat(web.find()).isTrue();
    return web.group(1);
  }

  @Test
  void restartsAWorkloadInANewProcess(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);
    String pid = findPid(console, project, services);

    int exitCode = console.cloudeko(project, services, "restart", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Restarted the workload web.\n");
    assertThat(findPid(console, project, services)).isNotEqualTo(pid);
  }

  @Test
  void restartsAStoppedWorkload(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);
    console.succeed(project, services, "stop", "web", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "restart", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(findPid(console, project, services)).isNotEmpty();
  }

  @Test
  void failsOnAWorkloadThatWasNeverApplied(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "restart", "web", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The state of the environment dev has no workloads.web. Apply it first.\n");
  }

  @Test
  void failsWithTwoWithoutTheWorkload(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "restart", "--env", "dev");

    assertThat(exitCode).isEqualTo(2);
  }
}
