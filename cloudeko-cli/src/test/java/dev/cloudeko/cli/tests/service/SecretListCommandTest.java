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
class SecretListCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  @Test
  void listsASecretThatHasAValue(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.setToken(console, services, "dev");

    int exitCode = console.cloudeko(project, services, "secret", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("SECRET\ntoken\n");
  }

  @Test
  void listsOnlyTheHeaderWithoutValues(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "secret", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("SECRET\n");
  }

  @Test
  void leavesOutADeletedSecret(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.setToken(console, services, "dev");
    console.cloudeko(project, services, "secret", "delete", "token", "--env", "dev");

    console.cloudeko(project, services, "secret", "list", "--env", "dev");

    assertThat(console.output()).isEqualTo("SECRET\n");
  }

  @Test
  void neverPrintsAValue(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.setToken(console, services, "dev");

    console.cloudeko(project, services, "secret", "list", "--env", "dev");

    assertThat(console.output()).doesNotContain(TestProject.TOKEN);
  }

  @Test
  void failsOnAnEnvironmentThatCloudekoYamlDoesNotHave(Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "secret", "list", "--env", "qa");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("qa");
  }
}
