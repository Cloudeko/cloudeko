package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class DestroyCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private TestProject testProject;

  @BeforeEach
  void writeProject(ProjectFolder project) {
    testProject = new TestProject(project, "web");
  }

  @Test
  void deletesEveryResourceAndStopsEveryWorkload(Console console, ProjectFolder project, ServiceDeployment services)
      throws TimeoutException {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "destroy", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  - workloads.client\n", "  - workloads.web\n", "  - artifacts.app\n",
        "  - secrets.token\n", "Plan for dev: 4 to delete\n").containsPattern(
            "\nApplied 4 changes in \\d+\\.\\ds\\. The state is at serial 8\\.\n$");
    assertThat(services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList()).noneMatch(process -> process.getId().startsWith("hello/"));
  }

  @Test
  void deletesWhatDependsOnAResourceFirst(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    console.cloudeko(project, services, "destroy", "--env", "dev");

    assertThat(console.output().indexOf("  - workloads.client"))
        .isLessThan(console.output().indexOf("  - workloads.web"));
    assertThat(console.output().indexOf("  - workloads.web")).isLessThan(console.output().indexOf("  - artifacts.app"));
  }

  @Test
  void printsEachResourceWhenItIsDeleted(Console console, ProjectFolder project, ServiceDeployment services) {
    testProject.apply(console, services);

    console.cloudeko(project, services, "destroy", "--env", "dev");

    assertThat(console.output().lines().filter(line -> line.startsWith("  ok "))
        .map(line -> line.replaceAll("^  ok +(\\S+) +(\\S+) .*$", "$2 $1")).toList()).hasSize(4)
        .containsSubsequence("deleted workloads.client", "deleted workloads.web", "deleted artifacts.app").contains(
            "deleted secrets.token");
  }

  @Test
  void printsNoChangesWhenNothingIsApplied(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "destroy", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Planning dev...\nNo changes.\nApplied 0 changes in 0.0s. The state is at "
        + "serial 0.\n");
  }

  @Test
  void deletesTheFolderOfTheEnvironmentWithItsSecrets(Console console, ProjectFolder project,
      ServiceDeployment services) {
    testProject.apply(console, services);

    int exitCode = console.cloudeko(project, services, "destroy", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(project.getDataFolder().resolve("environments/dev")).doesNotExist();
    console.succeed(project, services, "secret", "list", "--env", "dev");
    assertThat(console.output()).doesNotContain("token");
  }

  @Test
  void failsOnAnEnvironmentItDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "destroy", "--env", "production");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("production");
  }
}
