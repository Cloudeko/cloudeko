package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Orchestrator;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.orchestrator.impl.OrchestratorImpl;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.runtime.testing.fake.FakeProviderFactory;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystemException;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class DeployTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider fakeArtifacts = new FakeProvider(new ArtifactType(), calls);
  private final FakeProvider fakeBuilds = new FakeProvider(new BuildType(), calls);
  private final FakeProvider fakeSecrets = new FakeProvider(new SecretType(), calls);
  private final FakeProvider fakeWorkloads = new FakeProvider(new WorkloadType(), calls);
  private final List<FakeProvider> fakes = List.of(fakeArtifacts, fakeBuilds, fakeSecrets, fakeWorkloads);

  @Test
  void failsToCreateWithoutEachOptionNamingIt(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Project read = orchestrators.read(project);

    assertThat(catchThrowable(() -> Orchestrator.create(new OrchestratorOptions(), read)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The orchestrator options have no projectFolder.");
    assertThat(catchThrowable(() -> Orchestrator.create(orchestrators.options(project).setDataFolder(null), read)))
        .hasMessage("The orchestrator options have no dataFolder.");
    assertThat(catchThrowable(() -> Orchestrator.create(orchestrators.options(project).setRuntimeFolder(null), read)))
        .hasMessage("The orchestrator options have no runtimeFolder.");
    assertThat(catchThrowable(() -> Orchestrator.create(orchestrators.options(project).setSupervisorSocket(null), read)))
        .hasMessage("The orchestrator options have no supervisorSocket.");
    assertThat(catchThrowable(() -> Orchestrator.create(orchestrators.options(project).setArtifactsSocket(null), read)))
        .hasMessage("The orchestrator options have no artifactsSocket.");
    assertThat(catchThrowable(() -> Orchestrator.create(orchestrators.options(project).setKmsSocket(null), read)))
        .hasMessage("The orchestrator options have no kmsSocket.");
  }

  @Test
  void failsToCreateWithoutAProject(ProjectFolder project, OrchestratorDeployer orchestrators) {
    assertThat(catchThrowable(() -> Orchestrator.create(orchestrators.options(project), null)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The orchestrator has no project.");
  }

  @Test
  void createsWithEveryOption(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    assertThat(Orchestrator.create(orchestrators.options(project), orchestrators.read(project))).isNotNull();
  }

  @Test
  void failsToDeployAProjectWithoutANameOrVersion(ProjectFolder project, OrchestratorDeployer orchestrators) {
    Project unnamed = new Project().setVersion("1.0.0")
        .addEnvironment(new EnvironmentDefinition("dev", EnvironmentMode.LIVE, Map.of()));
    Project unversioned = new Project().setName("test")
        .addEnvironment(new EnvironmentDefinition("dev", EnvironmentMode.LIVE, Map.of()));

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes, unnamed)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The project has no name.");
    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes, unversioned)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The project has no version.");
  }

  @Test
  void failsToDeployAProjectWithoutAnEnvironment(ProjectFolder project, OrchestratorDeployer orchestrators) {
    Project bare = new Project().setName("test").setVersion("1.0.0");

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes, bare)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The project has no environment.");
  }

  @Test
  void keepsItsOwnCopyOfTheOptions(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    OrchestratorOptions options = orchestrators.options(project);
    Orchestrator orchestrator = new OrchestratorImpl(options, orchestrators.read(project), orchestrators.factories(fakes));
    options.setProjectFolder("elsewhere");

    vertx.deployVerticle(orchestrator).await(TIMEOUT);

    assertThat(orchestrator.getApplication().getName()).isEqualTo("weather");
  }

  @Test
  void hasNoApplicationBeforeItsDeployment(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Orchestrator orchestrator = new OrchestratorImpl(orchestrators.options(project), orchestrators.read(project),
        orchestrators.factories(fakes));

    assertThat(catchThrowable(orchestrator::getApplication))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("The orchestrator is not deployed.");
  }

  @Test
  void readsTheApplicationWhenDeployed(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);

    assertThat(application.getName()).isEqualTo("weather");
    assertThat(application.getVersion()).isEqualTo("1.0.0");
    assertThat(application.getTargets()).containsExactly(new Target().addLabel("os", "linux").addLabel("arch", "x64"),
        new Target().addLabel("os", "linux").addLabel("arch", "arm64"), new Target().addLabel("os", "windows")
            .addLabel("arch", "x64"));
  }

  @Test
  void givesCopiesOfItsTargets(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Application application = orchestrators.deploy(project, fakes);

    application.getTargets().getFirst().addLabel("os", "windows");

    assertThat(application.getTargets().getFirst().getLabels()).containsEntry("os", "linux");
  }

  @Test
  void failsToDeployOnAnErrorOfTheConfig(ProjectFolder project, OrchestratorDeployer orchestrators) throws IOException {
    project.edit("cloudeko.yaml", "    strip: 1\n    url:\n      select:\n        - when: {os: linux, arch: x64}\n"
        + "          value: https://github.com/adoptium",
        "    strip: one\n    url:\n      select:\n"
            + "        - when: {os: linux, arch: x64}\n          value: https://github.com/adoptium");

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes))).isInstanceOf(ProjectException.class)
        .hasMessage(project.getFolder().resolve(
            "cloudeko.yaml") + ":31:12: artifacts.java.strip must be an integer.");
  }

  @Test
  void failsToDeployOnAValuesFileThatIsNotValid(ProjectFolder project, OrchestratorDeployer orchestrators) throws IOException {
    project.append("staging.vars.yaml", "colour: red\n");

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes))).isInstanceOf(ProjectException.class)
        .hasMessageEndingWith(
            "staging.vars.yaml:2:9: the variable colour is not declared in variables.");
  }

  @Test
  void failsToDeployWithoutCloudekoYaml(ProjectFolder project, OrchestratorDeployer orchestrators) throws IOException {
    java.nio.file.Files.delete(project.getFolder().resolve("cloudeko.yaml"));

    assertThat(catchThrowable(() -> orchestrators.deploy(project, fakes))).isInstanceOf(FileSystemException.class);
  }

  @Test
  void deploysTheOrchestratorThatItCreatesWithoutCallingAService(Vertx vertx, ProjectFolder project,
      OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Orchestrator orchestrator = Orchestrator.create(orchestrators.options(project), orchestrators.read(project));

    vertx.deployVerticle(orchestrator).await(TIMEOUT);

    assertThat(orchestrator.getApplication().getName()).isEqualTo("weather");
  }

  @Test
  void failsToDeployWithoutAProviderOfASection(ProjectFolder project, OrchestratorDeployer orchestrators) {
    assertThat(catchThrowable(() -> orchestrators.deploy(project, List.of(fakeArtifacts, fakeBuilds,
        fakeWorkloads)))).isInstanceOf(ProjectException.class).hasMessageEndingWith(
            "cloudeko.yaml:26:5: no provider owns the section secrets.");
  }

  @Test
  void failsToDeployWhenTwoProvidersOwnASection(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    List<ProviderFactory<?, ?, ?>> factories = new ArrayList<>(orchestrators.factories(fakes));
    factories.add(new FakeProviderFactory(new FakeProvider(new ArtifactType(), calls)));
    Orchestrator orchestrator = new OrchestratorImpl(orchestrators.options(project), orchestrators.read(project), factories);

    assertThat(catchThrowable(() -> vertx.deployVerticle(orchestrator).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("Two providers own the section artifacts.");
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }
}
