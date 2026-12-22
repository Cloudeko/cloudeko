package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.impl.OrchestratorImpl;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class LiveTest {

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
        production: {mode: immutable, values: production.vars.yaml}
      builds:
        jar:
          dir: app
          command: [/bin/sh, -c, cp src/version.txt out.txt]
          inputs: [src/**]
          outputs: [out.txt]
      workloads:
        web: {run: once, command: [cat, "${builds.jar.dir}/out.txt"]}
        other: {run: once, command: [sleep, "1"]}
      """;

  private final List<String> calls = new ArrayList<>();
  private final RecordingProgress progress = new RecordingProgress();
  private final List<FakeProvider> fakes = List.of(new FakeProvider(new ArtifactType(), calls), new FakeProvider(
      new SecretType(), calls), new FakeProvider(new WorkloadType(), calls));

  private List<ProviderFactory<?, ?, ?>> factories(OrchestratorDeployer orchestrators) {
    List<ProviderFactory<?, ?, ?>> factories = new ArrayList<>(orchestrators.factories(fakes));
    factories.add(orchestrators.factory("builds"));
    return factories;
  }

  private ProjectFolder write(ProjectFolder project) {
    return project.config(PROJECT).file("dev.vars.yaml", "{}\n").file("production.vars.yaml", "{}\n").file(
        "app/src/version.txt", "1\n");
  }

  private Environment dev(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    return orchestrators.deployWith(write(project), factories(orchestrators)).environment("dev").progressHandler(progress);
  }

  private List<String> getEnds() {
    return progress.getCalls().stream().filter(call -> call.startsWith("plan finished") || call.startsWith(
        "apply finished") || call.startsWith("failed")).toList();
  }

  private ApplyResult nextApply(Environment dev) throws TimeoutException {
    Promise<ApplyResult> applied = Promise.promise();
    dev.progressHandler(event -> {
      if (event instanceof Progress.ApplyFinished finished) {
        applied.tryComplete(finished.result());
      }
    });
    return applied.future().await(TIMEOUT);
  }

  @Test
  void rebuildsAndReplacesWhatReadsABuildWhenItsSourcesChange(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    project.file("app/src/version.txt", "22\n");
    ApplyResult result = nextApply(dev);

    assertThat(result.getChanges()).extracting(change -> change.getAddress().toString() + " " + change.getAction())
        .containsExactly("builds.jar UPDATE", "workloads.web REPLACE");
    assertThat(project.read("app/out.txt")).isEqualTo("22\n");
  }

  @Test
  void tellsTheProgressHandlersOfTheEnvironmentAboutWhatItAppliesByItself(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    project.file("app/src/version.txt", "22\n");
    nextApply(dev);

    assertThat(getEnds()).containsExactly("plan finished 3", "apply finished 3", "plan finished 2",
        "apply finished 2");
  }

  @Test
  void sendsOneFailureForAChangeItCannotApply(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    Promise<Void> failed = Promise.promise();
    dev.progressHandler(event -> {
      if (event instanceof Progress.OperationFailed) {
        failed.tryComplete();
      }
    });

    Files.delete(project.getFolder().resolve("app/src/version.txt"));
    failed.future().await(TIMEOUT);
    vertx.timer(2500).await(TIMEOUT);

    assertThat(getEnds()).containsExactly("plan finished 3", "apply finished 3", "plan finished 2",
        getEnds().getLast()).last().asString().startsWith("failed: builds.jar failed: ");
  }

  @Test
  void appliesNothingWhileNoSourceChanges(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    vertx.timer(2500).await(TIMEOUT);

    assertThat(getEnds()).containsExactly("plan finished 3", "apply finished 3");
  }

  @Test
  void watchesOnlyFromItsFirstApply(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = dev(project, orchestrators);
    dev.plan().update().await(TIMEOUT);

    project.file("app/src/version.txt", "22\n");
    vertx.timer(2500).await(TIMEOUT);

    assertThat(getEnds()).containsExactly("plan finished 3");
    assertThat(project.getFolder().resolve("app/out.txt")).doesNotExist();
  }

  @Test
  void stopsWatchingWhenTheOrchestratorIsUndeployed(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    OrchestratorImpl orchestrator = new OrchestratorImpl(orchestrators.options(write(project)), orchestrators.read(project),
        factories(orchestrators));
    String deployment = vertx.deployVerticle(orchestrator).await(TIMEOUT);
    Environment dev = orchestrator.getApplication().environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);

    vertx.undeploy(deployment).await(TIMEOUT);
    project.file("app/src/version.txt", "22\n");
    vertx.timer(2500).await(TIMEOUT);

    assertThat(project.read("app/out.txt")).isEqualTo("1\n");
  }

  @Test
  void finishesTheApplyThatItStartedBeforeItIsUndeployed(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    write(project).edit("cloudeko.yaml", "cp src/version.txt out.txt", "sleep 1 && cp src/version.txt out.txt");
    OrchestratorImpl orchestrator = new OrchestratorImpl(orchestrators.options(project), orchestrators.read(project),
        factories(orchestrators));
    String deployment = vertx.deployVerticle(orchestrator).await(TIMEOUT);
    Environment dev = orchestrator.getApplication().environment("dev");
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    Promise<Void> started = Promise.promise();
    dev.progressHandler(event -> {
      if (event instanceof Progress.ChangeStarted) {
        started.tryComplete();
      }
    });

    project.file("app/src/version.txt", "22\n");
    started.future().await(TIMEOUT);
    vertx.undeploy(deployment).await(TIMEOUT);

    assertThat(project.read("app/out.txt")).isEqualTo("22\n");
  }

  @Test
  void refusesToPlanAnImmutableEnvironmentFromAProjectFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment production = orchestrators.deployWith(write(project), factories(orchestrators)).environment(
        "production").progressHandler(progress);

    Throwable failure = catchThrowable(() -> production.plan().update().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("The environment production is "
        + "immutable, and runs only from a bundle, not from the project folder " + project.getFolder() + ". Make one "
        + "with cloudeko build, then apply it.");
    assertThat(calls).isEmpty();
    assertThat(progress.getCalls()).containsExactly("failed: " + failure.getMessage());
  }

  @Test
  void refusesToPlanTheDestroyOfAnImmutableEnvironmentFromAProjectFolder(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment production = orchestrators.deployWith(write(project), factories(orchestrators)).environment(
        "production").progressHandler(progress);

    Throwable failure = catchThrowable(() -> production.plan().destroy().await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith("The environment production "
        + "is immutable");
    assertThat(progress.getCalls()).containsExactly("failed: " + failure.getMessage());
  }

  @Test
  void refusesToApplyAnImmutableEnvironmentFromAProjectFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment production = orchestrators.deployWith(write(project), factories(orchestrators)).environment(
        "production").progressHandler(progress);

    Throwable failure = catchThrowable(() -> production.apply(new Plan().setTarget(production.getTarget())).await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith("The environment production "
        + "is immutable");
    assertThat(calls).isEmpty();
    assertThat(project.getDataFolder().resolve("environments/production")).doesNotExist();
  }

  @Test
  void plansALiveEnvironmentFromAProjectFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    assertThat(dev(project, orchestrators).plan().update().await(TIMEOUT).getChanges()).isNotEmpty();
  }
}
