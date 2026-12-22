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
class SecretSetCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  @Test
  void setsASecretFromTheStandardInput(Console console, ProjectFolder project, ServiceDeployment services) {
    console.input(TestProject.TOKEN);

    int exitCode = console.cloudeko(project, services, "secret", "set", "token", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Set the secret token.\n");
    assertThat(console.cloudeko(project, services, "plan", "--env", "dev")).isZero();
  }

  @Test
  void neverPrintsTheValue(Console console, ProjectFolder project, ServiceDeployment services) {
    console.input(TestProject.TOKEN);

    console.cloudeko(project, services, "secret", "set", "token", "--env", "dev");

    assertThat(console.output()).doesNotContain(TestProject.TOKEN);
    assertThat(console.error()).doesNotContain(TestProject.TOKEN);
  }

  @Test
  void failsOnAnEmptyStandardInput(Console console, ProjectFolder project, ServiceDeployment services) {
    console.input("");

    int exitCode = console.cloudeko(project, services, "secret", "set", "token", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The standard input is empty, so it has no value for the secret token.\n");
    assertThat(console.cloudeko(project, services, "plan", "--env", "dev")).isEqualTo(1);
  }

  @Test
  void failsOnASecretThatCloudekoYamlDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    console.input(TestProject.TOKEN);

    int exitCode = console.cloudeko(project, services, "secret", "set", "password", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("password").doesNotContain(TestProject.TOKEN);
  }

  @Test
  void replacesTheValueItSetBefore(Console console, ProjectFolder project, ServiceDeployment services) {
    console.input("first");
    console.cloudeko(project, services, "secret", "set", "token", "--env", "dev");
    console.input(TestProject.TOKEN);

    int exitCode = console.cloudeko(project, services, "secret", "set", "token", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.cloudeko(project, services, "apply", "--env", "dev")).isZero();
  }
}
