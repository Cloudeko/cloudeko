package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.PackageChange;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.update.Package;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UpdateTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, new FakeProvider(new BuildType(), calls),
      new FakeProvider(new SecretType(), calls), new FakeProvider(new WorkloadType(), calls));

  private UpdateProject write(Vertx vertx, ProjectFolder project) throws GeneralSecurityException, TimeoutException {
    UpdateFeedServer server = new UpdateFeedServer(vertx).listen();
    UpdateProject updates = new UpdateProject(server);
    server.publish(updates.feed());
    updates.write(project);
    return updates;
  }

  private Environment production(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    return orchestrators.deploy(project, fakes).environment("production");
  }

  private void install(Environment production, String version) throws TimeoutException {
    production.apply(production.plan().install("weather", version).update().await(TIMEOUT)).await(TIMEOUT);
  }

  @Test
  void listsEachPackageWithTheVersionsOfTheFeed(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws GeneralSecurityException, TimeoutException {
    UpdateProject updates = write(vertx, project);

    List<Package> packages = production(project, orchestrators).updates().await(TIMEOUT);

    assertThat(packages).extracting(Package::getName).containsExactly("weather");
    assertThat(packages.getFirst().getInstalled()).isNull();
    assertThat(packages.getFirst().getVersions()).extracting(version -> version.getVersion() + " " + version
        .getNotes()).containsExactly("1.2.0 Hourly forecasts", "1.1.0 null", "1.3.0-windows null");
    assertThat(packages.getFirst().getVersions().getFirst().getDigests()).containsExactly(Map.entry(
        "linux-x64", updates.digest("12")));
  }

  @Test
  void plansTheInstallOfAVersionWithItsUrlAndSha256(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws GeneralSecurityException, TimeoutException {
    UpdateProject updates = write(vertx, project);
    Environment production = production(project, orchestrators);
    production.apply(production.plan().update().await(TIMEOUT)).await(TIMEOUT);

    Plan plan = production.plan().install("weather", "1.2.0").update().await(TIMEOUT);

    assertThat(plan.getPackages()).extracting(PackageChange::toJson).containsExactly(new JsonObject()
        .put("name", "weather")
        .put("version", "1.2.0")
        .put("url", updates.url("1.2.0"))
        .put("digest", updates.digest("12")));
    assertThat(plan.getChanges()).extracting(change -> change.getAddress() + " " + change.getAction() + " "
        + change.getReasons()).containsExactly("artifacts.weather UPDATE [url]",
            "workloads.weather REPLACE [env]", "workloads.frontend RESTART [workloads.weather]");
    assertThat(plan.getChanges().getFirst().getAfter().getString("url")).isEqualTo(updates.url("1.2.0"));
  }

  @Test
  void addsTheUrlOfAnInstalledVersionToTheArtifactLockOfTheProject(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws GeneralSecurityException, TimeoutException {
    UpdateProject updates = write(vertx, project);
    Project read = orchestrators.read(project);
    Environment production = orchestrators.deploy(orchestrators.options(project), read, orchestrators.factories(
        fakes)).environment("production");

    production.plan().install("weather", "1.2.0").update().await(TIMEOUT);

    assertThat(read.getArtifactLock().getDigests()).containsEntry(updates.url("1.2.0"), updates.digest("12"));
  }

  @Test
  void appliesTheVersionAndKeepsItInTheState(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws GeneralSecurityException, TimeoutException {
    UpdateProject updates = write(vertx, project);
    Environment production = production(project, orchestrators);

    install(production, "1.2.0");

    assertThat(fakeArtifacts.getKeys("artifacts.weather").getString("url")).isEqualTo(updates.url("1.2.0"));
    assertThat(project.state("production").getJsonObject("packages").getJsonObject("weather").getString("version")).isEqualTo(
        "1.2.0");
    assertThat(production(project, orchestrators).updates().await(TIMEOUT).getFirst().getInstalled()).isEqualTo(
        "1.2.0");
  }

  @Test
  void plansWithTheInstalledVersionAfterTheInstall(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws GeneralSecurityException, TimeoutException {
    write(vertx, project);
    install(production(project, orchestrators), "1.2.0");

    Plan plan = production(project, orchestrators).plan().update().await(TIMEOUT);

    assertThat(plan.isEmpty()).isTrue();
  }

  @Test
  void keepsTheVersionBeforeTheInstalledOne(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws GeneralSecurityException, TimeoutException {
    write(vertx, project);
    Environment production = production(project, orchestrators);
    install(production, "1.1.0");

    install(production, "1.2.0");

    JsonObject weather = project.state("production").getJsonObject("packages").getJsonObject("weather");
    assertThat(weather.getString("version")).isEqualTo("1.2.0");
    assertThat(weather.getJsonObject("previous").getString("version")).isEqualTo("1.1.0");
  }

  @Test
  void rollsBackToTheVersionBeforeTheInstalledOne(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws GeneralSecurityException, TimeoutException {
    UpdateProject updates = write(vertx, project);
    Environment production = production(project, orchestrators);
    install(production, "1.1.0");
    install(production, "1.2.0");

    Plan plan = production.plan().rollback("weather").update().await(TIMEOUT);
    production.apply(plan).await(TIMEOUT);

    assertThat(plan.getPackages()).extracting(PackageChange::toJson).containsExactly(new JsonObject()
        .put("name", "weather")
        .put("version", "1.1.0")
        .put("previousVersion", "1.2.0")
        .put("url", updates.url("1.1.0"))
        .put("digest", updates.digest("11")));
    assertThat(fakeArtifacts.getKeys("artifacts.weather").getString("url")).isEqualTo(updates.url("1.1.0"));
    JsonObject weather = project.state("production").getJsonObject("packages").getJsonObject("weather");
    assertThat(weather.getString("version")).isEqualTo("1.1.0");
    assertThat(weather.getJsonObject("previous").getString("version")).isEqualTo("1.2.0");
  }

  @Test
  void namesTheInstalledVersionAsThePreviousOneOfAnInstall(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws GeneralSecurityException, TimeoutException {
    write(vertx, project);
    Environment production = production(project, orchestrators);
    install(production, "1.1.0");

    Plan plan = production.plan().install("weather", "1.2.0").update().await(TIMEOUT);

    assertThat(plan.getPackages().getFirst().getPreviousVersion()).isEqualTo("1.1.0");
  }
}
