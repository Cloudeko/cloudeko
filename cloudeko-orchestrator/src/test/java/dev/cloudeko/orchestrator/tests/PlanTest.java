package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class PlanTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final List<List<String>> DEPENDENCIES = List.of(
      List.of("artifacts.cloudeko-state", "workloads.state"),
      List.of("artifacts.cloudeko-pubsub", "workloads.pubsub"),
      List.of("artifacts.java", "workloads.migrate-weather"),
      List.of("builds.weather-jar", "workloads.migrate-weather"),
      List.of("workloads.migrate-weather", "workloads.weather"),
      List.of("workloads.state", "workloads.weather"),
      List.of("workloads.pubsub", "workloads.weather"),
      List.of("artifacts.frontend", "workloads.frontend"),
      List.of("artifacts.node", "workloads.frontend"),
      List.of("artifacts.node", "builds.frontend-modules"),
      List.of("builds.frontend-modules", "artifacts.frontend"),
      List.of("workloads.weather", "workloads.frontend"),
      List.of("workloads.frontend", "workloads.proxy"),
      List.of("artifacts.proxy-config", "workloads.proxy"),
      List.of("artifacts.traefik", "workloads.proxy"));

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void createsEveryResourceOfTheTargetAtFirst(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Plan plan = orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT);

    assertThat(plan.isEmpty()).isFalse();
    assertThat(addresses(plan.getChanges())).containsExactlyInAnyOrder("artifacts.java", "artifacts.node",
        "artifacts.traefik", "artifacts.cloudeko-state", "artifacts.cloudeko-pubsub", "artifacts.frontend",
        "artifacts.proxy-config", "builds.weather-jar", "builds.frontend-modules", "workloads.state", "workloads.pubsub",
        "workloads.migrate-weather", "workloads.weather", "workloads.frontend", "workloads.proxy");
    assertThat(plan.getChanges()).allSatisfy(change -> {
      assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(change.getReasons()).isEmpty();
      assertThat(change.getBefore()).isNull();
    });
  }

  @Test
  void plansNothingWhenNoResourceIsNeeded(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Plan plan = orchestrators.deploy(project, fakes).environment("dev").plan().needed(List.of()).update().await(
        TIMEOUT);

    assertThat(plan.isEmpty()).isTrue();
  }

  @Test
  void plansANeededResourceAndWhatItReads(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Plan plan = orchestrators.deploy(project, fakes).environment("dev").plan().needed(List.of(new ResourceAddress(
        "artifacts.frontend"))).update().await(TIMEOUT);

    assertThat(addresses(plan.getChanges())).containsExactly("artifacts.node", "builds.frontend-modules",
        "artifacts.frontend");
  }

  @Test
  void plansTheNeededResourcesOfEachCall(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Plan plan = orchestrators.deploy(project, fakes).environment("dev").plan().needed(List.of(new ResourceAddress(
        "builds.weather-jar"))).needed(List.of(new ResourceAddress("artifacts.java"))).update().await(TIMEOUT);

    assertThat(addresses(plan.getChanges())).containsExactlyInAnyOrder("builds.weather-jar", "artifacts.java");
  }

  @Test
  void ordersEveryResourceAfterWhatItRefersTo(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<String> order = addresses(
        orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT).getChanges());

    assertThat(DEPENDENCIES).isNotEmpty()
        .allSatisfy(pair -> assertThat(order.indexOf(pair.get(0))).isLessThan(order.indexOf(pair
            .get(1))));
  }

  @Test
  void showsTheEvaluatedKeysOfEachChange(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT)
        .getChanges();

    JsonObject weather = change(changes, "workloads.weather").getAfter();
    assertThat(weather.getJsonArray("command")).isEqualTo(new JsonArray().add("/artifacts/java/bin/java").add(
        "-Xmx256m").add("-jar").add("/builds/weather-jar/target/weather.jar"));
    assertThat(weather.getJsonObject("env").getString("STATE_SOCKET")).isEqualTo("/run/state/state.sock");
    assertThat(weather.getJsonObject("env").getString("FAVOURITES_URL")).isEqualTo("sqlite:favourites.db");
    assertThat(change(changes, "artifacts.java").getAfter().getInteger("strip")).isEqualTo(1);
    assertThat(change(changes, "workloads.frontend").getAfter().getJsonObject("env").getString("WEATHER_URL"))
        .isEqualTo("http://127.0.0.1:8081");
  }

  @Test
  void masksASensitiveValueInThePlan(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("production").plan().update().await(TIMEOUT)
        .getChanges();

    JsonObject environmentVariables = change(changes, "workloads.weather").getAfter().getJsonObject("env");
    assertThat(environmentVariables.getString("FAVOURITES_PASSWORD")).isEqualTo("(sensitive)");
    assertThat(environmentVariables.getString("FAVOURITES_URL")).isEqualTo("postgresql://db.internal:5432/weather");
    assertThat(changes.toString()).doesNotContain("hunter2");
  }

  @Test
  void findsNoChangeAfterAnApply(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    Plan plan = dev.plan().update().await(TIMEOUT);

    assertThat(plan.isEmpty()).isTrue();
    assertThat(plan.getChanges()).isEmpty();
  }

  @Test
  void findsNoChangeAfterAnApplyOfAPlanWithSensitiveValues(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws IOException, TimeoutException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    Environment production = orchestrators.deploy(project, fakes).environment("production");
    production.apply(production.plan().update().await(TIMEOUT)).await(TIMEOUT);

    Plan plan = production.plan().update().await(TIMEOUT);

    assertThat(plan.isEmpty()).isTrue();
    assertThat(plan.toJson().encode()).doesNotContain("hunter2");
  }

  @Test
  void writesNoSensitiveValueIntoThePlanAfterTheSecretIsApplied(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws IOException, TimeoutException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    Environment production = orchestrators.deploy(project, fakes).environment("production");
    production.apply(production.plan().update().await(TIMEOUT)).await(TIMEOUT);

    Plan replaced = production.plan()
        .replace(new ResourceAddress("secrets.favourites-password"))
        .update()
        .await(TIMEOUT);

    assertThat(replaced.getChanges()).isNotEmpty();
    assertThat(replaced.toJson().encode()).doesNotContain("hunter2");
  }

  @Test
  void showsAKeyThatReadsAnAttributeKnownOnlyAfterTheApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.append("cloudeko.yaml", "\n  watcher:\n    run: once\n    command: [watch, \"pid-${workloads.state.pid}\"]\n");

    ResourceChange watcher = change(
        orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT).getChanges(),
        "workloads.watcher");

    assertThat(watcher.getAfter().getValue("command")).isEqualTo("(known after apply)");
    assertThat(watcher.getAfter().getString("run")).isEqualTo("once");
  }

  @Test
  void ordersAWorkloadAfterWhatItWaitsFor(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.append("cloudeko.yaml", "  migrate:\n    run: once\n    command: [migrate]\n    wait_for: [workloads.proxy]\n");

    List<String> order = addresses(
        orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT).getChanges());

    assertThat(order.indexOf("workloads.proxy")).isLessThan(order.indexOf("workloads.migrate"));
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  private List<String> addresses(List<ResourceChange> changes) {
    return changes.stream().map(change -> change.getAddress().toString()).toList();
  }

  private ResourceChange change(List<ResourceChange> changes, String address) {
    return changes.stream().filter(change -> change.getAddress().toString().equals(address)).findFirst().orElseThrow();
  }
}
