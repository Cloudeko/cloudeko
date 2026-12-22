package dev.cloudeko.cli.tests.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class StopCommandTest {

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  @Test
  void stopsOneWorkloadAndKeepsTheOthers(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "stop", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Stopped the workload web.\n");
    console.succeed(project, services, "status", "--env", "dev");
    assertThat(console.output()).containsPattern("\nweb +stopped +- +0\n").containsPattern(
        "\nclient +succeeded +- +0\n");
  }

  @Test
  void stopsEveryWorkloadOfTheEnvironmentWithoutAName(Console console, ProjectFolder project,
      ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "stop", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Stopped every workload of dev.\n");
    console.succeed(project, services, "status", "--env", "dev");
    assertThat(console.output()).containsPattern("\nweb +stopped +- +0\n").containsPattern(
        "\nclient +stopped +- +0\n");
  }

  @Test
  void keepsTheState(Console console, ProjectFolder project, ServiceDeployment services) throws IOException {
    testProject.apply(console, services);
    String state = Files.readString(project.getDataFolder().resolve("environments/dev/state.json"));

    console.succeed(project, services, "stop", "--env", "dev");

    assertThat(Files.readString(project.getDataFolder().resolve("environments/dev/state.json"))).isEqualTo(state);
  }

  @Test
  void succeedsOnAWorkloadThatIsStopped(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);
    console.succeed(project, services, "stop", "web", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "stop", "web", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Stopped the workload web.\n");
  }

  @Test
  void succeedsOnAWorkloadThatWasNeverApplied(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "stop", "web", "--env", "dev");

    assertThat(exitCode).isZero();
  }

  @Test
  void failsOnAWorkloadThatCloudekoYamlDoesNotHave(Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "stop", "database", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith("The project has no workload database");
  }
}
