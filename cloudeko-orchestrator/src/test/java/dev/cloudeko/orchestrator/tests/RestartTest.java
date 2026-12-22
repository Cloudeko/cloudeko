package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.ResourceAddress;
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
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class RestartTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final String PROJECT = """
      name: test
      version: 1.0.0
      labels:
        os: [linux]
        arch: [x64]
      targets:
        - {os: linux, arch: x64}
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      artifacts:
        tools: {path: tools}
      workloads:
        database:
          run: always
          command: [database]
          ready: {tcp: "127.0.0.1:5432"}
        migrate:
          run: once
          command: [migrate, "${workloads.database.data}"]
        api:
          run: always
          wait_for: [workloads.migrate]
          command: [api]
          env: {DATABASE: "${workloads.database.data}"}
          ready: {tcp: "127.0.0.1:8081"}
        web:
          run: always
          wait_for: [workloads.api]
          command: ["${artifacts.tools.dir}/web"]
          ready: {tcp: "127.0.0.1:8080"}
        report:
          run: once
          wait_for: [workloads.api]
          command: [report]
      """;

  private final List<String> calls = new ArrayList<>();
  private final List<FakeProvider> fakes = List.of(new FakeProvider(new ArtifactType(), calls), new FakeProvider(
      new BuildType(), calls), new FakeProvider(new SecretType(), calls), new FakeProvider(new WorkloadType(), calls));

  private Environment applied(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    calls.clear();
    return dev;
  }

  private List<String> describe(List<ResourceChange> changes) {
    return changes.stream().map(change -> change.getAddress() + " " + change.getAction() + " " + change.getReasons())
        .toList();
  }

  @BeforeEach
  void writeProject(ProjectFolder project) {
    project.config(PROJECT).file("dev.vars.yaml", "{}\n");
  }

  @Test
  void restartsEachAlwaysThatDependsOnAReplacedWorkloadInGraphOrder(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    Plan plan = dev.plan().replace(new ResourceAddress("workloads.api")).update().await(TIMEOUT);

    assertThat(describe(plan.getChanges())).containsExactly("workloads.api REPLACE []",
        "workloads.web RESTART [workloads.api]");
  }

  @Test
  void restartsWhatDependsOnARestartedWorkloadInTurn(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    Plan plan = dev.plan().replace(new ResourceAddress("workloads.database")).update().await(TIMEOUT);

    assertThat(describe(plan.getChanges())).containsExactly("workloads.database REPLACE []",
        "workloads.api RESTART [workloads.database]", "workloads.web RESTART [workloads.api]");
  }

  @Test
  void restartsAnAlwaysThatWaitsForAOnceThatRunsAgain(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    Plan plan = dev.plan().replace(new ResourceAddress("workloads.migrate")).update().await(TIMEOUT);

    assertThat(describe(plan.getChanges())).containsExactly("workloads.migrate REPLACE []",
        "workloads.api RESTART [workloads.migrate]", "workloads.web RESTART [workloads.api]");
  }

  @Test
  void neverRestartsAOnce(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    Plan plan = dev.plan().replace(new ResourceAddress("workloads.database")).update().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString()).doesNotContain(
        "workloads.migrate", "workloads.report");
  }

  @Test
  void replacesWhatReadsAReplacedResourceOfAnotherSectionRatherThanRestartingIt(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    Plan plan = dev.plan().replace(new ResourceAddress("artifacts.tools")).update().await(TIMEOUT);

    assertThat(describe(plan.getChanges())).containsExactly("artifacts.tools REPLACE []",
        "workloads.web REPLACE [artifacts.tools]");
  }

  @Test
  void replacesADependentWhoseOwnKeysChangedInsteadOfRestartingIt(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    applied(project, orchestrators);
    project.edit("cloudeko.yaml", "command: [\"${artifacts.tools.dir}/web\"]", "command: [\"${artifacts.tools.dir}/web\", "
        + "--verbose]");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    Plan plan = dev.plan().replace(new ResourceAddress("workloads.api")).update().await(TIMEOUT);

    assertThat(describe(plan.getChanges())).containsExactly("workloads.api REPLACE []",
        "workloads.web REPLACE [command]");
  }

  @Test
  void restartsNothingWhenNothingChanged(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applied(project, orchestrators);

    assertThat(dev.plan().update().await(TIMEOUT).isEmpty()).isTrue();
  }

  @Test
  void appliesARestartAsADeleteAndAnApplyAfterWhatItDependsOn(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applied(project, orchestrators);
    Plan plan = dev.plan().replace(new ResourceAddress("workloads.database")).update().await(TIMEOUT);

    ApplyResult result = dev.apply(plan).await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.database", "apply workloads.database",
        "delete workloads.api", "apply workloads.api", "delete workloads.web", "apply workloads.web");
    assertThat(describe(result.getChanges())).containsExactly("workloads.database REPLACE []",
        "workloads.api RESTART [workloads.database]", "workloads.web RESTART [workloads.api]");
  }

  @Test
  void skipsARestartWhenNothingItDependsOnWasReplacedAtTheApply(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applied(project, orchestrators);
    Plan plan = dev.plan().replace(new ResourceAddress("workloads.api")).update().await(TIMEOUT);
    Plan restartsOnly = new Plan(plan.toJson()).setChanges(plan.getChanges().stream().filter(change -> change
        .getAction() == ChangeAction.RESTART).toList());

    ApplyResult result = dev.apply(restartsOnly).await(TIMEOUT);

    assertThat(calls).isEmpty();
    assertThat(result.getChanges()).isEmpty();
  }
}
