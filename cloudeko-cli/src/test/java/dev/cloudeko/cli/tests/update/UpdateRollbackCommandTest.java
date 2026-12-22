package dev.cloudeko.cli.tests.update;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestFeedServer;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.security.GeneralSecurityException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class UpdateRollbackCommandTest {

  @BeforeEach
  void startFeed(Vertx vertx, ProjectFolder project) throws GeneralSecurityException, TimeoutException {
    new TestFeedServer(vertx).start().addVersion("2", "Hourly forecasts", TestFeedServer.TARGET).addVersion("1", null,
        TestFeedServer.TARGET).writeProject(project);
  }

  private void installBoth(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "1", "--env", "dev");
    console.succeed(project, services, "update", "install", "app", "2", "--env", "dev");
  }

  @Test
  void installsTheVersionBeforeTheInstalledOneAgain(Console console, ProjectFolder project,
      ServiceDeployment services) {
    installBoth(console, project, services);

    int exitCode = console.cloudeko(project, services, "update", "rollback", "app", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  ~ artifacts.app (url)\n").containsPattern(
        "\n  ok +artifacts\\.app +updated +\\d+\\.\\ds\n").containsPattern(
            "\n  ok +workloads\\.show +replaced +\\d+\\.\\ds\n");
    JsonObject installed = project.state("dev").getJsonObject("packages").getJsonObject("app");
    assertThat(installed.getString("version")).isEqualTo("1");
    assertThat(installed.getJsonObject("previous").getString("version")).isEqualTo("2");
    console.cloudeko(project, services, "logs", "show", "--env", "dev");
    assertThat(console.output()).isEqualTo("app 1\n");
  }

  @Test
  void goesBackToTheVersionItRolledBackFromTheSecondTime(Console console, ProjectFolder project,
      ServiceDeployment services) {
    installBoth(console, project, services);
    console.succeed(project, services, "update", "rollback", "app", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "rollback", "app", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(project.state("dev").getJsonObject("packages").getJsonObject("app").getString("version")).isEqualTo("2");
  }

  @Test
  void failsWhenNothingWasInstalled(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "rollback", "app", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The environment keeps no version of app before the installed one, so there "
        + "is nothing to roll back to.\n");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsWhenOnlyOneVersionWasInstalled(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "2", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "rollback", "app", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The environment keeps no version of app before the installed one, so there "
        + "is nothing to roll back to.\n");
    assertThat(project.state("dev").getJsonObject("packages").getJsonObject("app").getString("version")).isEqualTo("2");
  }

  @Test
  void failsOnAPackageTheProjectDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "rollback", "weather", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The updates of the project have no package weather.\n");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      update rollback --env dev       | A package from updates.packages in cloudeko.yaml is required for this command.
      update rollback app 1 --env dev | Unexpected argument '1': cloudeko update rollback takes one argument
      """)
  void failsWithTwoWithoutExactlyAPackage(String line, String error, Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, line.split(" "));

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).startsWith(error + "\n").contains("Usage: cloudeko update rollback");
  }
}
