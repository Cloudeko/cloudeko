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
class SecretDeleteCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  @Test
  void deletesAValueSoThePlanFailsUntilItIsSetAgain(Console console, ProjectFolder project,
      ServiceDeployment services) {
    testProject.setToken(console, services, "dev");

    int exitCode = console.cloudeko(project, services, "secret", "delete", "token", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Deleted the secret token.\n");
    assertThat(console.cloudeko(project, services, "plan", "--env", "dev")).isEqualTo(1);
    assertThat(console.error()).contains("token");
  }

  @Test
  void canSetTheValueAgainAfterADelete(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.setToken(console, services, "dev");
    console.cloudeko(project, services, "secret", "delete", "token", "--env", "dev");

    testProject.setToken(console, services, "dev");

    assertThat(console.cloudeko(project, services, "plan", "--env", "dev")).isZero();
  }

  @Test
  void succeedsOnASecretWithoutAValue(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "secret", "delete", "token", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Deleted the secret token.\n");
  }

  @Test
  void failsOnASecretThatCloudekoYamlDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "secret", "delete", "password", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("password");
  }

  @Test
  void neverPrintsTheValue(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.setToken(console, services, "dev");

    console.cloudeko(project, services, "secret", "delete", "token", "--env", "dev");

    assertThat(console.output()).doesNotContain(TestProject.TOKEN);
    assertThat(console.error()).doesNotContain(TestProject.TOKEN);
  }
}
