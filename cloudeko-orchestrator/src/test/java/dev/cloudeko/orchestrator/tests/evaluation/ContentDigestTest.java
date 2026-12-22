package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.tests.OrchestratorDeployer;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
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
class ContentDigestTest {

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
      variables:
        tool: {type: string}
      artifacts:
        tool: {path: tool}
        other: {path: other}
      workloads:
      """;

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, new FakeProvider(new BuildType(), calls),
      new FakeProvider(new SecretType(), calls), fakeWorkloads);

  @BeforeEach
  void writeValues(ProjectFolder project) {
    project.file("dev.vars.yaml", "tool: ${artifacts.tool.dir}/bin\n");
  }

  private List<ResourceChange> replanAfterChange(ProjectFolder project, OrchestratorDeployer orchestrators, String workloads,
      String address) throws TimeoutException {
    project.config(PROJECT + workloads);
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    fakeArtifacts.change(address, "digest", "sha256:rebuilt");
    return dev.plan().update().await(TIMEOUT).getChanges();
  }

  @Test
  void replacesWhatReadsAResourceWhoseContentChanged(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<ResourceChange> changes = replanAfterChange(project, orchestrators,
        "  client: {run: once, command: [\"${artifacts.tool.dir}/run\"]}\n", "artifacts.tool");

    assertThat(changes).extracting(change -> change.getAddress().toString()).containsExactly("workloads.client");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(changes.getFirst().getReasons()).containsExactly("artifacts.tool");
    assertThat(changes.getFirst().getBefore().getString("artifacts.tool")).isNotEqualTo("sha256:rebuilt");
    assertThat(changes.getFirst().getAfter().getString("artifacts.tool")).isEqualTo("sha256:rebuilt");
  }

  @Test
  void replacesWhatReadsAVariableThatReadsAResourceWhoseContentChanged(ProjectFolder project,
      OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<ResourceChange> changes = replanAfterChange(project, orchestrators,
        "  client: {run: once, command: [\"${var.tool}\"]}\n", "artifacts.tool");

    assertThat(changes).extracting(change -> change.getAddress().toString()).containsExactly("workloads.client");
    assertThat(changes.getFirst().getReasons()).containsExactly("artifacts.tool");
  }

  @Test
  void keepsWhatReadsNoResourceWhoseContentChanged(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<ResourceChange> changes = replanAfterChange(project, orchestrators, """
          client: {run: once, command: ["${artifacts.tool.dir}/run", "${var.tool}"]}
        """, "artifacts.other");

    assertThat(changes).isEmpty();
  }

  @Test
  void findsNoChangeWhenOnlyTheOrderOfAMapChanged(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.config(PROJECT + "  client: {run: once, command: [run], env: {A: '1', B: '2'}}\n");
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    project.edit("cloudeko.yaml", "{A: '1', B: '2'}", "{B: '2', A: '1'}");

    assertThat(orchestrators.deploy(project, fakes).environment("dev").plan().update().await(TIMEOUT).isEmpty()).isTrue();
  }
}
