package dev.cloudeko.cli.tests.update;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestFeedServer;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.security.GeneralSecurityException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class UpdatePlanCommandTest {

  @BeforeEach
  void startFeed(Vertx vertx, ProjectFolder project) throws GeneralSecurityException, TimeoutException {
    new TestFeedServer(vertx).start().addVersion("2", "Hourly forecasts", TestFeedServer.TARGET).addVersion("1", null,
        TestFeedServer.TARGET).writeProject(project);
  }

  @Test
  void printsWhatInstallingAVersionChanges(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "1", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "plan", "app", "2", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).matches("""
        Planning dev\\.\\.\\.
          ~ artifacts\\.app \\(url\\)
              url: http://127\\.0\\.0\\.1:\\d+/app/1/app\\.txt -> http://127\\.0\\.0\\.1:\\d+/app/2/app\\.txt
          -/\\+ workloads\\.show \\(command\\)
              command: \\["/bin/sh","-c","cat .*/files/app\\.txt"\\] -> \\(known after apply\\)
        Plan for dev: 1 to update, 1 to replace
        """);
    assertThat(console.error()).isEmpty();
  }

  @Test
  void appliesNothing(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "1", "--env", "dev");

    console.cloudeko(project, services, "update", "plan", "app", "2", "--env", "dev");

    assertThat(console.output()).doesNotContain("Applying ", "  ok ", "Applied ");
    assertThat(project.state("dev").getJsonObject("packages").getJsonObject("app").getString("version")).isEqualTo("1");
    console.cloudeko(project, services, "logs", "show", "--env", "dev");
    assertThat(console.output()).isEqualTo("app 1\n");
  }

  @Test
  void printsEveryResourceOfAFirstInstall(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "plan", "app", "2", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  + artifacts.app\n", "  + workloads.show\n").endsWith(
        "Plan for dev: 2 to create\n");
    assertThat(project.getDataFolder().resolve("environments/dev/state.json")).doesNotExist();
  }

  @Test
  void failsOnAVersionTheFeedDoesNotList(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "plan", "app", "9", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The update feed lists no version 9 of app.\n");
    assertThat(console.output()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      ''      | A package from updates.packages in cloudeko.yaml is required for this command.
      app     | A version of the package from the update feed is required for this command.
      app 2 3 | Unexpected argument '3': cloudeko update plan takes 2 arguments
      """)
  void failsWithTwoWithoutExactlyAPackageAndAVersion(String arguments, String error, Console console,
      ProjectFolder project, ServiceDeployment services) {
    String line = ("update plan " + arguments + " --env dev").replaceAll(" +", " ");

    int exitCode = console.cloudeko(project, services, line.split(" "));

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).startsWith(error + "\n").contains(
        "Usage: cloudeko update plan [-h] --env=<env> <PACKAGE> <VERSION>");
    assertThat(project.getDataFolder().resolve("environments/dev/state.json")).doesNotExist();
  }
}
