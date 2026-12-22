package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;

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
class ChangePlanTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void replacesAWorkloadWhoseKeyChangedAndNothingThatDoesNotReadIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    project.edit("dev.vars.yaml", "memory: 256m", "memory: 1g");

    List<ResourceChange> changes = orchestrators.deploy(project, fakes)
        .environment("dev")
        .plan()
        .update()
        .await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.weather", "workloads.frontend", "workloads.proxy");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(changes.getFirst().getReasons()).containsExactly("command");
    assertThat(changes.getFirst().getBefore().getJsonArray("command").getString(1)).isEqualTo("-Xmx256m");
    assertThat(changes.getFirst().getAfter().getJsonArray("command").getString(1)).isEqualTo("-Xmx1g");
    assertThat(changes.subList(1, 3)).extracting(ResourceChange::getAction).containsOnly(ChangeAction.RESTART);
  }

  @Test
  void updatesAResourceWhoseProviderDoesNotReplaceIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);
    project.edit("cloudeko.yaml", "    path: proxy\n", "    path: routes\n");

    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("artifacts.proxy-config");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(changes.getFirst().getReasons()).containsExactly("path");
  }

  @Test
  void namesAKeyThatIsGoneAsAReason(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);
    project.edit("cloudeko.yaml", "    strip: 1\n    url:\n      select:\n        - when: {os: linux, arch: x64}\n"
        + "          value: https://github.com/adoptium",
        "    url:\n      select:\n"
            + "        - when: {os: linux, arch: x64}\n          value: https://github.com/adoptium");

    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("artifacts.java");
    assertThat(changes.getFirst().getReasons()).containsExactly("strip");
  }

  @Test
  void replacesAResourceThatItIsAskedToReplace(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    List<ResourceChange> changes = dev.plan().replace(new ResourceAddress("workloads.weather")).update().await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.weather", "workloads.frontend", "workloads.proxy");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(changes.getFirst().getReasons()).isEmpty();
  }

  @Test
  void createsAResourceItIsAskedToReplaceWhenItDoesNotExist(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan()
        .replace(new ResourceAddress("workloads.weather")).update()
        .await(TIMEOUT)
        .getChanges();

    assertThat(change(changes, "workloads.weather").getAction()).isEqualTo(ChangeAction.CREATE);
  }

  @Test
  void plansOnlyAResourceAndWhatDependsOnIt(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan()
        .only(new ResourceAddress("workloads.frontend")).update()
        .await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.frontend", "workloads.proxy");
    assertThat(change(changes, "workloads.frontend").getAfter().getValue("env")).isEqualTo("(known after apply)");
  }

  @Test
  void plansOnlySeveralResources(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan()
        .only(new ResourceAddress("artifacts.node"))
        .only(new ResourceAddress("artifacts.traefik"))
        .update().await(
            TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("artifacts.node", "artifacts.traefik",
        "builds.frontend-modules", "artifacts.frontend", "workloads.frontend", "workloads.proxy");
  }

  @Test
  void deletesAResourceThatTheConfigNoLongerHas(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    project.edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    when: {env: production}\n"
        + "    run: always\n");

    List<ResourceChange> changes = orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.proxy");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.DELETE);
    assertThat(changes.getFirst().getAfter()).isNull();
    assertThat(changes.getFirst().getBefore().getString("run")).isEqualTo("always");
  }

  @Test
  void createsAResourceAgainWhenItsProviderNoLongerHasIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    fakeArtifacts.forget("artifacts.proxy-config");

    List<ResourceChange> changes = dev.plan().update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("artifacts.proxy-config");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.CREATE);
  }

  @Test
  void plansTheProjectItWasDeployedWithWhenItsFilesChange(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    project.append("dev.vars.yaml", "colour: red\n");

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).hasSize(15);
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

  private Future<ApplyResult> apply(Environment environment) throws TimeoutException {
    return environment.apply(environment.plan().update().await(TIMEOUT));
  }
}
