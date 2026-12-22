package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UpdateFailureTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final List<FakeProvider> fakes = List.of(new FakeProvider(new ArtifactType(), calls), new FakeProvider(
      new BuildType(), calls), new FakeProvider(new SecretType(), calls), new FakeProvider(new WorkloadType(), calls));
  private UpdateFeedServer server;
  private UpdateProject updates;

  @BeforeEach
  void serveFeed(Vertx vertx) throws GeneralSecurityException, TimeoutException {
    server = new UpdateFeedServer(vertx).listen();
    updates = new UpdateProject(server);
    server.publish(updates.feed());
  }

  private Environment production(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    return orchestrators.deploy(updates.write(project), fakes).environment("production");
  }

  private Throwable installFailure(Environment production, String name, String version) {
    return catchThrowable(() -> production.plan().install(name, version).update().await(TIMEOUT));
  }

  @Test
  void failsToInstallAPackageThatTheUpdatesDoNotName(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    assertThat(installFailure(production(project, orchestrators), "frontend", "1.2.0"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The updates of the project have no package frontend.");
  }

  @Test
  void failsToInstallAVersionThatTheFeedDoesNotList(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    assertThat(installFailure(production(project, orchestrators), "weather", "9.9.9"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The update feed lists no version 9.9.9 of weather.");
  }

  @Test
  void failsToInstallAVersionWithoutAFileForTheMachine(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    assertThat(installFailure(production(project, orchestrators), "weather", "1.3.0-windows"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The update feed lists no file of weather 1.3.0-windows for the target linux-x64.");
  }

  @Test
  void failsToInstallFromAFeedWhoseSignatureDoesNotMatch(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment production = production(project, orchestrators);
    server.replaceWithoutSigning(updates.feed().put("forged", true));

    assertThat(installFailure(production, "weather", "1.2.0")).isInstanceOf(GeneralSecurityException.class)
        .hasMessage("The signature of the update feed " + server.getFeed() + " does not match the key of updates.");
    assertThat(calls).isEmpty();
  }

  @Test
  void failsToListAFeedWhoseSignatureDoesNotMatch(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment production = production(project, orchestrators);
    server.replaceWithoutSigning(updates.feed().put("forged", true));

    assertThat(catchThrowable(() -> production.updates().await(TIMEOUT))).isInstanceOf(
        GeneralSecurityException.class);
  }

  @Test
  void failsToRollBackWithoutAnInstalledVersion(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Throwable failure = catchThrowable(() -> production(project, orchestrators).plan().rollback("weather").update()
        .await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("The environment keeps no version of "
        + "weather before the installed one, so there is nothing to roll back to.");
  }

  @Test
  void failsToRollBackWhenOnlyOneVersionWasInstalled(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment production = production(project, orchestrators);
    production.apply(production.plan().install("weather", "1.2.0").update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(catchThrowable(() -> production.plan().rollback("weather").update().await(TIMEOUT))).hasMessage(
        "The environment keeps no version of weather before the installed one, so there is nothing to roll back to.");
  }

  @Test
  void failsToRollBackAPackageThatTheUpdatesDoNotName(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    assertThat(catchThrowable(() -> production(project, orchestrators).plan().rollback("frontend").update().await(
        TIMEOUT))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The updates of the project have no package frontend.");
  }

  @Test
  void failsToInstallOrListWithoutUpdates(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment production = orchestrators.deploy(updates.writeWithoutUpdates(project), fakes).environment(
        "production");

    assertThat(installFailure(production, "weather", "1.2.0")).isInstanceOf(IllegalStateException.class)
        .hasMessage("The project has no updates.");
    assertThat(catchThrowable(() -> production.updates().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("The project has no updates.");
  }

  @Test
  void failsOnAFeedThatIsNotAFeed(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, GeneralSecurityException {
    Environment production = production(project, orchestrators);
    server.publish(new JsonObject().put("versions", new JsonObject()));

    assertThat(catchThrowable(() -> production.updates().await(TIMEOUT))).hasMessage("The update feed "
        + server.getFeed() + " is not a feed: it has no packages");
  }
}
