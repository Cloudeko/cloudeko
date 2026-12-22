package dev.cloudeko.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.annotation.BuildInputs;
import dev.cloudeko.model.annotation.BuildOutputs;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.ProjectPath;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.WaitFor;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WeatherExampleTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String EXAMPLE = Path.of("..", "examples", "weather").toAbsolutePath().normalize()
      .toString();

  private Project project;

  @BeforeEach
  void readExample(Vertx vertx) throws TimeoutException {
    project = ProjectReader.create(vertx).read(EXAMPLE).await(TIMEOUT);
  }

  private Resource resource(String address) {
    return project.getResources().get(new ResourceAddress(address));
  }

  private List<ResourceAddress> waitsFor(String address) {
    return resource(address).getAnnotations(WaitFor.class).stream().map(WaitFor::address).toList();
  }

  @Test
  void readsTheApplication() {
    assertThat(project.getName()).isEqualTo("weather");
    assertThat(project.getVersion()).isEqualTo(System.getProperty("cloudeko.version"));
    assertThat(project.getTargets()).containsExactly(Map.of("os", "linux", "arch", "x64"), Map.of("os", "linux",
        "arch", "arm64"), Map.of("os", "windows", "arch", "x64"));
    assertThat(project.getEnvironments()).containsOnlyKeys("dev", "staging", "production");
    assertThat(project.getEnvironments().get("dev").mode()).isEqualTo(EnvironmentMode.LIVE);
    assertThat(project.getEnvironments().get("staging").mode()).isEqualTo(EnvironmentMode.IMMUTABLE);
    assertThat(project.getEnvironments().get("production").mode()).isEqualTo(EnvironmentMode.IMMUTABLE);
  }

  @Test
  void keepsThePasswordSecretToProduction() {
    Resource password = resource("secrets.favourites-password");

    assertThat(password).isInstanceOf(Secret.class);
    assertThat(password.getWhen().labels()).isEqualTo(Map.of("env", Set.of("production")));
    assertThat(project.getEnvironments().get("production").values()).containsKey("favourites-password");
    assertThat(project.getEnvironments().get("dev").values()).doesNotContainKey("favourites-password");
  }

  @Test
  void runsStateAndPubsubAsWorkloadsLikeAnyOther() {
    assertThat(project.getResources().keySet()).filteredOn(address -> address.getSection().equals("workloads"))
        .containsExactly(new ResourceAddress("workloads.state"), new ResourceAddress("workloads.pubsub"),
            new ResourceAddress("workloads.migrate-weather"), new ResourceAddress("workloads.weather"),
            new ResourceAddress("workloads.frontend"), new ResourceAddress("workloads.proxy"));
    assertThat(List.of(resource("workloads.state"), resource("workloads.pubsub"))).allSatisfy(workload -> {
      assertThat(workload).isInstanceOf(Workload.class);
      assertThat(workload.getAnnotation(ReadyCheck.class)).isInstanceOf(SocketReadyCheck.class);
    });
    assertThat(resource("workloads.migrate-weather").getAnnotation(ReadyCheck.class)).isNull();
    assertThat(List.of(resource("workloads.weather"), resource("workloads.frontend"), resource("workloads.proxy")))
        .allSatisfy(workload -> assertThat(workload.getAnnotation(ReadyCheck.class)).isInstanceOf(
            HttpReadyCheck.class));
  }

  @Test
  void startsEachWorkloadAfterTheOneItWaitsFor() {
    assertThat(waitsFor("workloads.weather")).containsExactly(new ResourceAddress("workloads.migrate-weather"));
    assertThat(waitsFor("workloads.frontend")).containsExactly(new ResourceAddress("workloads.weather"));
    assertThat(waitsFor("workloads.proxy")).containsExactly(new ResourceAddress("workloads.frontend"));
    assertThat(waitsFor("workloads.state")).isEmpty();
  }

  @Test
  void downloadsEachUrlArtifactForEveryTargetFromTheLock() {
    List<String> downloads = List.of("artifacts.java", "artifacts.node", "artifacts.traefik",
        "artifacts.cloudeko-state", "artifacts.cloudeko-pubsub");

    assertThat(downloads).allSatisfy(address -> {
      Select<String> url = (Select<String>) resource(address).getAnnotation(Download.class).url();
      assertThat(url.getEntries()).extracting(entry -> entry.when().labels()).containsExactly(Map.of("os", Set.of(
          "linux"), "arch", Set.of("x64")), Map.of("os", Set.of("linux"), "arch", Set.of("arm64")), Map.of("os",
              Set
                  .of("windows"),
              "arch", Set.of("x64")));
      assertThat(url.getEntries()).allSatisfy(entry -> assertThat(project.getArtifactLock().get(((Literal<String>) entry
          .value()).getValue())).startsWith("sha256:"));
    });
    assertThat(project.getArtifactLock().getDigests()).hasSize(15);
  }

  @Test
  void routesTheProxyThroughAPathArtifact() {
    assertThat(((Literal<String>) resource("artifacts.proxy-config").getAnnotation(ProjectPath.class).path())
        .getValue()).isEqualTo("proxy");
    assertThat(Path.of(EXAMPLE, "proxy", "routes.yaml")).isRegularFile();
    assertThat(project.getResources().keySet()).noneMatch(address -> address.getSection().equals("files"));
  }

  @Test
  void buildsTheJarFromGitAndTheModulesFromTheirLockFile() {
    assertThat(resource("builds.weather-jar").getAnnotation(BuildInputs.class)).isNull();
    assertThat(((ValueList<String>) resource("builds.weather-jar").getAnnotation(BuildOutputs.class).globs())
        .getItems()).extracting(glob -> (Object) ((Literal<?>) glob).getValue()).containsExactly("target/weather.jar");
    assertThat(resource("builds.frontend").getAnnotation(BuildInputs.class)).isNotNull();
    assertThat(resource("builds.frontend").getAnnotation(BuildOutputs.class)).isNotNull();
  }

  @Test
  void validatesForEveryTargetAndEnvironment(ProjectFolder folder, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    orchestrators.deploy(orchestrators.options(folder, services).setProjectFolder(EXAMPLE), project).validate().await(
        TIMEOUT);
  }

  @Test
  void failsToDeployWhenADownloadHasNoUrlForATarget(ProjectFolder folder, OrchestratorDeployer orchestrators,
      ServiceDeployment services) {
    ((Artifact) resource("artifacts.java")).setUrl(new Select<String>().when(new Selector(Map.of("os", Set.of(
        "linux"))), "https://example.com/java.tar.gz"));

    assertThat(catchThrowable(() -> orchestrators.deploy(orchestrators.options(folder, services).setProjectFolder(
        EXAMPLE), project))).hasMessageContaining("artifacts.java").hasMessageContaining("windows");
  }
}
