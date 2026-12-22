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

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class UpdateListCommandTest {

  private TestFeedServer feed;

  @BeforeEach
  void startFeed(Vertx vertx, ProjectFolder project) throws GeneralSecurityException, TimeoutException {
    feed = new TestFeedServer(vertx).start().addVersion("2", "Hourly forecasts", TestFeedServer.TARGET).addVersion("1",
        null, TestFeedServer.TARGET);
    feed.writeProject(project);
  }

  @Test
  void printsEveryVersionOfTheFeedWithItsNotesWhenNoneIsInstalled(Console console, ProjectFolder project,
      ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("""
        PACKAGE  UPDATE  NOTES
        app      2       Hourly forecasts
        app      1       -
        """);
    assertThat(console.error()).isEmpty();
  }

  @Test
  void printsOnlyTheVersionsNewerThanTheInstalledOne(Console console, ProjectFolder project,
      ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "1", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("""
        PACKAGE  UPDATE  NOTES
        app      1 -> 2  Hourly forecasts
        """);
  }

  @Test
  void printsOnlyTheHeaderWhenTheNewestVersionIsInstalled(Console console, ProjectFolder project,
      ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "2", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("PACKAGE  UPDATE  NOTES\n");
  }

  @Test
  void printsTheNewerVersionsAgainAfterARollback(Console console, ProjectFolder project,
      ServiceDeployment services) {
    console.succeed(project, services, "update", "install", "app", "1", "--env", "dev");
    console.succeed(project, services, "update", "install", "app", "2", "--env", "dev");
    console.succeed(project, services, "update", "rollback", "app", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("""
        PACKAGE  UPDATE  NOTES
        app      1 -> 2  Hourly forecasts
        """);
  }

  @Test
  void printsOnlyTheHeaderForAFeedWithoutVersions(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws GeneralSecurityException, TimeoutException {
    new TestFeedServer(vertx).start().writeProject(project);

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("PACKAGE  UPDATE  NOTES\n");
  }

  @Test
  void failsWhenTheSignatureDoesNotMatchTheKey(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws GeneralSecurityException {
    project.edit("cloudeko.yaml", feed.getKey(), new TestFeedServer(vertx).getKey());

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The signature of the update feed " + feed.getFeedUrl() + " does not match "
        + "the key of updates.\n");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsWhenTheFeedDoesNotAnswer(Console console, ProjectFolder project, ServiceDeployment services) {
    project.edit("cloudeko.yaml", "feed: " + feed.getFeedUrl(), "feed: http://127.0.0.1:1/feed.json");

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("127.0.0.1:1");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsForAProjectWithoutUpdates(Console console, ProjectFolder project, ServiceDeployment services) {
    String config = project.read("cloudeko.yaml");
    project.config(config.substring(0, config.indexOf("updates:")));

    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The project has no updates.\n");
  }

  @Test
  void failsOnAnEnvironmentItDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "update", "list", "--env", "production");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("production");
  }
}
