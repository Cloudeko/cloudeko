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
class UpdateInstallCommandTest {

  private TestFeedServer feed;

  @BeforeEach
  void startFeed(Vertx vertx, ProjectFolder project) throws GeneralSecurityException, TimeoutException {
    feed = new TestFeedServer(vertx).start().addVersion("3", "Only for another target", "plan9-x64").addVersion("2",
        "Hourly forecasts", TestFeedServer.TARGET).addVersion("1", null, TestFeedServer.TARGET);
    feed.writeProject(project);
  }

  @Test
  void installsAVersionAndKeepsItInTheState(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "install", "app", "1", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  + artifacts.app\n").containsPattern(
        "\n  ok +artifacts\\.app +created +\\d+\\.\\ds\n").containsPattern(
            "\n  ok +workloads\\.show +created +\\d+\\.\\ds\n")
        .containsPattern(
            "\nApplied 2 changes in \\d+\\.\\ds\\. The state is at serial 3\\.\n$");
    assertThat(project.state("dev").getJsonObject("packages").getJsonObject("app").getString("version")).isEqualTo("1");
    assertThat(console.error()).isEmpty();
  }

  @Test
  void runsTheFileOfTheVersionItInstalled(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "2", "--env", "dev");

    console.cloudeko(project, services, "logs", "show", "--env", "dev");

    assertThat(console.output()).isEqualTo("app 2\n");
  }

  @Test
  void replacesTheInstalledVersionWithANewerOne(Console console, ProjectFolder project, ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "1", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "install", "app", "2", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  ~ artifacts.app (url)\n").containsPattern(
        "\n  ok +workloads\\.show +replaced +\\d+\\.\\ds\n");
    JsonObject installed = project.state("dev").getJsonObject("packages").getJsonObject("app");
    assertThat(installed.getString("version")).isEqualTo("2");
    assertThat(installed.getJsonObject("previous").getString("version")).isEqualTo("1");
    console.cloudeko(project, services, "logs", "show", "--env", "dev");
    assertThat(console.output()).isEqualTo("app 2\n");
  }

  @Test
  void changesNothingWhenTheVersionIsInstalledAlready(Console console, ProjectFolder project,
      ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "2", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "install", "app", "2", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).startsWith("Planning dev...\nNo changes.\n");
  }

  @Test
  void failsOnAVersionTheFeedDoesNotList(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "install", "app", "9", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The update feed lists no version 9 of app.\n");
    assertThat(project.getDataFolder().resolve("environments/dev/state.json")).doesNotExist();
  }

  @Test
  void failsOnAVersionWithoutAFileForThisTarget(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "install", "app", "3", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The update feed lists no file of app 3 for the target "
        + TestFeedServer.TARGET + ".\n");
  }

  @Test
  void failsOnAPackageTheProjectDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "install", "weather", "1", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The updates of the project have no package weather.\n");
  }

  @Test
  void installsNothingWhenTheSignatureDoesNotMatchTheKey(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws GeneralSecurityException {
    project.edit("cloudeko.yaml", feed.getKey(), new TestFeedServer(vertx).getKey());

    int exitCode = console.cloudeko(project, services, "update", "install", "app", "2", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The signature of the update feed " + feed.getFeedUrl() + " does not match "
        + "the key of updates.\n");
    assertThat(project.getDataFolder().resolve("environments/dev/state.json")).doesNotExist();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      ''      | A package from updates.packages in cloudeko.yaml is required for this command.
      app     | A version of the package from the update feed is required for this command.
      app 2 3 | Unexpected argument '3': cloudeko update install takes 2 arguments
      """)
  void failsWithTwoWithoutExactlyAPackageAndAVersion(String arguments, String error, Console console,
      ProjectFolder project, ServiceDeployment services) {
    String line = ("update install " + arguments + " --env dev").replaceAll(" +", " ");

    int exitCode = console.cloudeko(project, services, line.split(" "));

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).startsWith(error + "\n").contains(
        "Usage: cloudeko update install [-h] --env=<env> <PACKAGE> <VERSION>");
    assertThat(project.getDataFolder().resolve("environments/dev/state.json")).doesNotExist();
  }
}
