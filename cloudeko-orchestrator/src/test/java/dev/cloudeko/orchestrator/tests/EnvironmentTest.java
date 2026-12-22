package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class EnvironmentTest {

  private static final String MACHINE_OS = System.getProperty("os.name").toLowerCase().startsWith("windows")
      ? "windows"
      : System.getProperty("os.name").toLowerCase();

  private static final String MACHINE_ARCH = switch (System.getProperty("os.arch")) {
    case "amd64", "x86_64" -> "x64";
    case "aarch64" -> "arm64";
    default -> System.getProperty("os.arch");
  };

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void validatesEveryEnvironmentForEveryTarget(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    Application application = orchestrators.deploy(project, fakes);

    application.validate().await(TIMEOUT);
    project.edit("staging.vars.yaml", "units: metric", "units: metric\nmemory: ${var.nothing}");
    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes))).isInstanceOf(ProjectException.class)
        .hasMessageEndingWith("staging.vars.yaml:2:9: ${var.nothing}: the variable nothing is not declared in "
            + "variables.");
  }

  @Test
  void givesEachEnvironmentItsNameModeTargetAndFolder(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);

    Environment dev = application.environment("dev");
    Environment production = application.environment("production");

    assertThat(dev.getName()).isEqualTo("dev");
    assertThat(dev.getMode()).isEqualTo(EnvironmentMode.LIVE);
    assertThat(production.getMode()).isEqualTo(EnvironmentMode.IMMUTABLE);
    assertThat(dev.getTarget().getLabels()).containsEntry("env", "dev").containsKeys("os", "arch");
    assertThat(dev.getTarget().toString()).isEqualTo("{os=" + MACHINE_OS + ", arch=" + MACHINE_ARCH + ", env=dev}");
    assertThat(dev.getFolder()).isEqualTo(project.getFolder().toString());
    assertThat(application.environment("dev")).isSameAs(dev);
  }

  @Test
  void listsEveryEnvironmentInTheOrderOfTheConfig(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);

    assertThat(application.environments()).extracting(Environment::getName, Environment::getMode).containsExactly(
        tuple("dev", EnvironmentMode.LIVE), tuple("staging", EnvironmentMode.IMMUTABLE), tuple("production",
            EnvironmentMode.IMMUTABLE));
    assertThat(application.environments().getFirst()).isSameAs(application.environment("dev"));
  }

  @Test
  void listsEnvironmentsThatCannotBeChanged(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);

    assertThat(catchThrowable(() -> application.environments().clear())).isInstanceOf(
        UnsupportedOperationException.class);
    assertThat(application.environments()).hasSize(3);
  }

  @Test
  void failsOnAnEnvironmentThatIsNotDeclared(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);

    assertThat(catchThrowable(() -> application.environment("qa"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The project has no environment qa.");
  }

  @Test
  void failsOnAWorkloadOrSecretThatIsNotDeclared(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(dev.workload("weather").getName()).isEqualTo("weather");
    assertThat(dev.workload("wether").getName()).isEqualTo("wether");
    assertThat(catchThrowable(() -> dev.workload("wether").status().await(TIMEOUT))).isInstanceOf(
        IllegalArgumentException.class).hasMessage(
            "The project has no workload wether for the target "
                + dev.getTarget() + ".");
    assertThat(List.<Supplier<Future<?>>> of(() -> dev.workload("wether").logging().last(10), () -> dev.workload(
        "wether").logging().stream(), () -> dev.workload("wether").logging().stdout().last(10), () -> dev
            .workload(
                "wether")
            .logging().stderr().stream(),
        () -> dev.workload("wether").start(), () -> dev.workload("wether")
            .stop(),
        () -> dev.workload("wether").restart())).allSatisfy(
            call -> assertThat(catchThrowable(
                () -> call.get().await(TIMEOUT))).isInstanceOf(IllegalArgumentException.class).hasMessage(
                    "The project has no workload wether for the target " + dev.getTarget() + "."));
    assertThat(dev.secret("token").getName()).isEqualTo("token");
    assertThat(catchThrowable(() -> dev.secret("token").set(Buffer.buffer("a")).await(TIMEOUT))).isInstanceOf(
        IllegalArgumentException.class).hasMessage("The project has no secret token.");
    assertThat(catchThrowable(() -> dev.secret("token").delete().await(TIMEOUT))).isInstanceOf(
        IllegalArgumentException.class).hasMessage("The project has no secret token.");
  }

  @Test
  void failsOnAWorkloadThatIsNotForTheTarget(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    project.edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    when: {env: production}\n"
        + "    run: always\n");

    Application application = orchestrators.deploy(project, fakes);

    assertThat(application.environment("production").workload("proxy").getName()).isEqualTo("proxy");
    assertThat(catchThrowable(() -> application.environment("dev").workload("proxy").status().await(TIMEOUT)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void findsAWorkloadInTheStateThatTheConfigNoLongerHasForTheTarget(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException, IOException {
    apply(orchestrators.deploy(project, fakes).environment("dev")).await(TIMEOUT);
    project.edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    when: {env: production}\n"
        + "    run: always\n");

    Environment dev = orchestrators.deploy(project, fakes).environment("dev");

    assertThat(catchThrowable(() -> dev.workload("proxy").status().await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("The provider of workloads shows no status.");
    assertThat(dev.workloads().await(TIMEOUT)).extracting(Workload::getName).contains("proxy");
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  private Future<ApplyResult> apply(Environment environment) throws TimeoutException {
    return environment.apply(environment.plan().update().await(TIMEOUT));
  }
}
