package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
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
class DestroyTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final List<List<String>> DEPENDENTS = List.of(
      List.of("workloads.proxy", "workloads.frontend"),
      List.of("workloads.proxy", "artifacts.proxy-config"),
      List.of("workloads.frontend", "workloads.weather"),
      List.of("workloads.weather", "workloads.state"),
      List.of("workloads.weather", "workloads.migrate-weather"),
      List.of("workloads.state", "artifacts.cloudeko-state"));

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void deletesEveryResourceWhatDependsOnItFirst(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    calls.clear();

    List<ResourceChange> changes = dev.plan().destroy().await(TIMEOUT).getChanges();
    dev.apply(dev.plan().destroy().await(TIMEOUT)).await(TIMEOUT);

    assertThat(changes).hasSize(15).allSatisfy(change -> {
      assertThat(change.getAction()).isEqualTo(ChangeAction.DELETE);
      assertThat(change.getAfter()).isNull();
      assertThat(change.getBefore()).isNotNull();
    });
    assertThat(DEPENDENTS).isNotEmpty().allSatisfy(pair -> {
      assertThat(addresses(changes).indexOf(pair.get(0))).isLessThan(addresses(changes).indexOf(pair.get(1)));
      assertThat(calls.indexOf("delete " + pair.get(0)))
          .isLessThan(calls.indexOf("delete " + pair.get(1)));
    });
    assertThat(project.getDataFolder().resolve("environments/dev")).doesNotExist();
  }

  @Test
  void keepsTheValueOfASecretOutOfItsDeletion(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    Environment production = orchestrators.deploy(project, fakes).environment("production");
    production.apply(production.plan().update().await(TIMEOUT)).await(TIMEOUT);

    List<ResourceChange> changes = production.plan().destroy().await(TIMEOUT).getChanges();

    assertThat(changes).filteredOn(change -> change.getAddress().toString().equals("secrets.favourites-password"))
        .singleElement().satisfies(change -> {
          assertThat(change.getBefore()).isNotNull();
          assertThat(change.toJson().encode()).doesNotContain("hunter2");
        });
  }

  @Test
  void createsEverythingAgainAfterADestroy(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    dev.apply(dev.plan().destroy().await(TIMEOUT)).await(TIMEOUT);

    List<ResourceChange> changes = dev.plan().update().await(TIMEOUT).getChanges();

    assertThat(changes).hasSize(15).allMatch(change -> change.getAction() == ChangeAction.CREATE);
  }

  @Test
  void deletesTheFolderOfTheEnvironmentAndKeepsTheOthers(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "production: {mode: immutable", "production: {mode: live");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    Environment production = orchestrators.deploy(project, fakes).environment("production");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    production.apply(production.plan().update().await(TIMEOUT)).await(TIMEOUT);

    dev.apply(dev.plan().destroy().await(TIMEOUT)).await(TIMEOUT);

    assertThat(project.getDataFolder().resolve("environments/dev")).doesNotExist();
    assertThat(project.state("production").getJsonObject("resources")).hasSize(16);
  }

  @Test
  void deletesTheFolderOfAnEnvironmentWithAnEmptyState(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.plan().update().await(TIMEOUT);

    dev.apply(dev.plan().destroy().await(TIMEOUT)).await(TIMEOUT);

    assertThat(project.getDataFolder().resolve("environments/dev")).doesNotExist();
  }

  @Test
  void keepsTheFolderOfTheEnvironmentWhenItDeletesOnlyAResource(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    dev.apply(dev.plan().only(new ResourceAddress("workloads.proxy")).destroy().await(TIMEOUT)).await(TIMEOUT);

    assertThat(project.state("dev").getJsonObject("resources")).hasSize(14);
  }

  @Test
  void plansNothingForAnEmptyState(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    assertThat(orchestrators.deploy(project, fakes).environment("dev").plan().destroy().await(TIMEOUT).isEmpty()).isTrue();
  }

  @Test
  void deletesOnlyAResourceAndWhatDependsOnIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    List<ResourceChange> changes = dev.plan().only(new ResourceAddress("workloads.weather")).destroy().await(TIMEOUT)
        .getChanges();
    dev.apply(dev.plan().only(new ResourceAddress("workloads.weather")).destroy().await(TIMEOUT)).await(TIMEOUT);

    assertThat(addresses(changes)).containsExactly("workloads.proxy", "workloads.frontend", "workloads.weather");
    assertThat(project.state("dev").getJsonObject("resources").fieldNames()).hasSize(12).contains("workloads.state",
        "artifacts.java");
  }

  @Test
  void deletesAResourceThatTheConfigNoLongerHasFirst(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);
    project.edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    when: {env: production}\n"
        + "    run: always\n");

    List<String> order = addresses(
        orchestrators.deploy(project, fakes).environment("dev").plan().destroy().await(TIMEOUT).getChanges());

    assertThat(order).hasSize(15);
    assertThat(order.getFirst()).isEqualTo("workloads.proxy");
  }

  @Test
  void failsOnReplace(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().replace(new ResourceAddress("workloads.weather")).destroy().await(TIMEOUT)))
        .isInstanceOf(
            IllegalStateException.class)
        .hasMessage("A destroy plan cannot replace resources or install packages, and this plan replaces workloads.weather.");
  }

  @Test
  void failsOnNeeded(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().needed(List.of(new ResourceAddress("builds.weather-jar"))).destroy()
        .await(TIMEOUT))).isInstanceOf(IllegalStateException.class).hasMessage(
            "A destroy plan cannot be limited to the resources that other resources read, because it deletes every "
                + "resource that depends on a deleted one.");
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  private List<String> addresses(List<ResourceChange> changes) {
    return changes.stream().map(change -> change.getAddress().toString()).toList();
  }

  private Future<ApplyResult> apply(Environment environment) throws TimeoutException {
    return environment.apply(environment.plan().update().await(TIMEOUT));
  }
}
