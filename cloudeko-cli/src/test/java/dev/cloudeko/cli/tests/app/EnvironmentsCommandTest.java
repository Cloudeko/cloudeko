package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.junit5.VertxExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class EnvironmentsCommandTest {

  @Test
  void printsEachEnvironmentWithItsModeAndTarget(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").addEnvironment("production", "immutable");

    int exitCode = console.cloudeko(project, services, "environments");

    assertThat(exitCode).isZero();
    assertThat(console.output().lines().toList()).hasSize(3);
    assertThat(console.output()).matches("ENVIRONMENT +MODE +TARGET\n"
        + "dev +live +\\{os=[^,]+, arch=[^,]+, env=dev}\n"
        + "production +immutable +\\{os=[^,]+, arch=[^,]+, env=production}\n");
  }

  @Test
  void printsTheOnlyEnvironment(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "environments");

    assertThat(exitCode).isZero();
    assertThat(console.output()).matches("ENVIRONMENT +MODE +TARGET\ndev +live +\\{os=[^,]+, arch=[^,]+, env=dev}\n");
  }

  @Test
  void failsWithoutAProject(Console console) {
    int exitCode = console.run("environments");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The command line has no --project, the folder of cloudeko.yaml.\n");
  }
}
