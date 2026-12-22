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
class StatusCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  @Test
  void printsEachWorkloadWithItsState(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "status", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output().lines().toList()).hasSize(3).first().asString().matches(
        "WORKLOAD +STATE +PID +RESTARTS");
    assertThat(console.output()).containsPattern("\nweb +running +\\d+ +0\n").containsPattern(
        "\nclient +succeeded +- +0\n");
  }

  @Test
  void printsOnlyTheHeaderBeforeAnApply(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "status", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("WORKLOAD  STATE  PID  RESTARTS\n");
  }

  @Test
  void printsOnlyTheHeaderAfterADestroy(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);
    console.cloudeko(project, services, "destroy", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "status", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("WORKLOAD  STATE  PID  RESTARTS\n");
  }

  @Test
  void failsOnAnEnvironmentItDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "status", "--env", "staging");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("staging");
  }
}
