package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ApplyTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final List<List<String>> DEPENDENCIES = List.of(
      List.of("artifacts.cloudeko-state", "workloads.state"),
      List.of("artifacts.java", "workloads.weather"),
      List.of("workloads.state", "workloads.weather"),
      List.of("workloads.migrate-weather", "workloads.weather"),
      List.of("workloads.weather", "workloads.frontend"),
      List.of("workloads.frontend", "workloads.proxy"),
      List.of("artifacts.proxy-config", "workloads.proxy"),
      List.of("artifacts.node", "builds.frontend-modules"),
      List.of("builds.frontend-modules", "artifacts.frontend"),
      List.of("artifacts.frontend", "workloads.frontend"));

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void appliesEveryResourceAfterWhatItRefersTo(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);

    assertThat(calls).hasSize(15).allMatch(call -> call.startsWith("apply "));
    assertThat(DEPENDENCIES).isNotEmpty()
        .allSatisfy(pair -> assertThat(calls.indexOf("apply " + pair.get(0))).isLessThan(calls
            .indexOf("apply " + pair.get(1))));
  }

  @Test
  void appliesResourcesThatDoNotDependOnEachOtherAtTheSameTime(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Promise<Void> gate = Promise.promise();
    fakeArtifacts.hold(gate);
    Future<ApplyResult> applied = apply(orchestrators.deploy(project, fakes).environment("dev"));

    while (fakeArtifacts.getStarted() < 6) {
      vertx.timer(10).await(TIMEOUT);
    }

    assertThat(applied.isComplete()).isFalse();
    assertThat(calls).doesNotContain("apply workloads.state", "apply workloads.weather",
        "apply builds.frontend-modules", "apply artifacts.frontend");
    gate.complete();
    assertThat(applied.await(TIMEOUT).getChanges()).hasSize(15);
  }

  @Test
  void givesEachProviderTheKeysEvaluatedWithTheAttributesOfTheApply(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.append("cloudeko.yaml", "\n  watcher:\n    run: once\n    command: [watch, \"pid-${workloads.state.pid}\"]\n");

    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);

    long pid = project.state("dev").getJsonObject("resources").getJsonObject("workloads.state").getJsonObject("attributes")
        .getLong("pid");
    assertThat(fakeWorkloads.getKeys("workloads.watcher").getJsonArray("command").getString(1))
        .isEqualTo("pid-" + pid);
    assertThat(fakeWorkloads.getKeys("workloads.state").getJsonArray("command").getString(1)).isEqualTo(
        "/data/state");
  }

  @Test
  void givesASensitiveValueToItsProviderAndNeverStoresIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    apply(orchestrators.deploy(project, fakes).environment("production")).await(TIMEOUT);

    assertThat(fakeWorkloads.getKeys("workloads.weather").getJsonObject("env").getString(
        "FAVOURITES_PASSWORD")).isEqualTo("hunter2");
    assertThat(
        project.state("production").getJsonObject("resources").getJsonObject("secrets.favourites-password").getJsonObject(
            "attributes"))
        .isEqualTo(new JsonObject());
    assertThat(Files.readString(project.getFolder().resolve(".cloudeko/environments/production/state.json"))).doesNotContain(
        "hunter2");
  }

  @Test
  void keepsTheStateOfEachEnvironmentInItsOwnFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);
    Environment production = orchestrators.deploy(project, fakes).environment("production");

    List<ResourceChange> changes = production.plan().update().await(TIMEOUT).getChanges();
    production.apply(production.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(changes).hasSize(16).allMatch(change -> change.getAction() == ChangeAction.CREATE);
    assertThat(project.state("dev").getJsonObject("target").getString("env")).isEqualTo("dev");
    assertThat(project.state("production").getJsonObject("target").getString("env")).isEqualTo("production");
    assertThat(project.getDataFolder().resolve("state.json")).doesNotExist();
  }

  @Test
  void writesTheStateAfterEachResource(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    ApplyResult result = apply(orchestrators.deploy(project, fakes).environment("dev"))
        .await(TIMEOUT);

    JsonObject state = project.state("dev");
    assertThat(result.getSerial()).isEqualTo(15);
    assertThat(state.getLong("serial")).isEqualTo(15);
    assertThat(state.getJsonObject("app")).isEqualTo(new JsonObject().put("name", "weather").put("version",
        "1.0.0"));
    assertThat(state.getJsonObject("target").getString("env")).isEqualTo("dev");
    JsonObject weather = state.getJsonObject("resources").getJsonObject("workloads.weather");
    assertThat(weather.getString("type")).isEqualTo("workloads");
    assertThat(weather.getJsonObject("keys").fieldNames()).containsExactlyInAnyOrder("run", "command", "env",
        "ready");
    assertThat(weather.getJsonObject("keys").getString("command")).matches("hmac-sha256:[0-9a-f]{64}");
    assertThat(weather.getJsonObject("attributes").getString("data")).isEqualTo("/data/weather");
    assertThat(Files.exists(project.getFolder().resolve(".cloudeko/environments/dev/state.json.tmp"))).isFalse();
  }

  @Test
  void returnsTheChangesItApplied(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Plan plan = dev.plan().update().await(TIMEOUT);

    ApplyResult result = dev.apply(plan).await(TIMEOUT);

    assertThat(result.getChanges()).extracting(ResourceChange::toJson).isEqualTo(plan.getChanges().stream().map(
        ResourceChange::toJson).toList());
  }

  @Test
  void writesNothingForAPlanWithoutChanges(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    calls.clear();

    ApplyResult result = dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(result.getSerial()).isEqualTo(15);
    assertThat(result.getChanges()).isEmpty();
    assertThat(calls).isEmpty();
  }

  @Test
  void stopsAWorkloadBeforeItStartsItsReplacement(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    JsonObject before = project.state("dev").getJsonObject("resources").getJsonObject("workloads.weather").getJsonObject(
        "attributes");
    calls.clear();
    project.edit("dev.vars.yaml", "memory: 256m", "memory: 1g");
    Environment edited = orchestrators.deploy(project, fakes).environment("dev");

    edited.apply(edited.plan().update().await(TIMEOUT)).await(TIMEOUT);

    assertThat(calls).startsWith("delete workloads.weather", "apply workloads.weather");
    assertThat(fakeWorkloads.getPrior("workloads.weather")).isEqualTo(before);
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  private Future<ApplyResult> apply(Environment environment) throws TimeoutException {
    return environment.apply(environment.plan().update().await(TIMEOUT));
  }
}
