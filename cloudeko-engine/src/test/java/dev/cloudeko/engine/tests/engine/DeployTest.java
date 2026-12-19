package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.Application;
import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.EnvironmentMode;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.impl.EngineImpl;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.FileSystemException;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class DeployTest extends EngineTest {

  @Test
  void failsToCreateWithoutEachOptionNamingIt() {
    assertThat(catchThrowable(() -> Engine.create(new EngineOptions()))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The engine options have no projectFolder.");
    assertThat(catchThrowable(() -> Engine.create(options().setDataFolder(null)))).hasMessage(
        "The engine options have no dataFolder.");
    assertThat(catchThrowable(() -> Engine.create(options().setSupervisorSocket(null)))).hasMessage(
        "The engine options have no supervisorSocket.");
    assertThat(catchThrowable(() -> Engine.create(options().setArtifactsSocket(null)))).hasMessage(
        "The engine options have no artifactsSocket.");
    assertThat(catchThrowable(() -> Engine.create(options().setKmsSocket(null)))).hasMessage(
        "The engine options have no kmsSocket.");
  }

  @Test
  void createsWithEveryOption() {
    assertThat(Engine.create(options())).isNotNull();
  }

  @Test
  void keepsItsOwnCopyOfTheOptions() throws TimeoutException {
    EngineOptions options = options();
    Engine engine = new EngineImpl(options, (vertx, clients, application, environment) -> List.copyOf(providers
        .values()));
    options.setProjectFolder("elsewhere");

    vertx.deployVerticle(engine).await(TIMEOUT);

    assertThat(engine.getApplication().getName()).isEqualTo("weather");
  }

  @Test
  void hasNoApplicationBeforeItsDeployment() {
    assertThat(catchThrowable(() -> engine().getApplication())).isInstanceOf(IllegalStateException.class)
        .hasMessage("The engine is not deployed.");
  }

  @Test
  void readsTheApplicationWhenDeployed() throws TimeoutException {
    Application application = deploy();

    assertThat(application.getName()).isEqualTo("weather");
    assertThat(application.getVersion()).isEqualTo("1.0.0");
    assertThat(application.getTargets()).containsExactly(new Target().addLabel("os", "linux").addLabel("arch", "x64"),
        new Target().addLabel("os", "linux").addLabel("arch", "arm64"), new Target().addLabel("os", "windows")
            .addLabel("arch", "x64"));
  }

  @Test
  void givesCopiesOfItsTargets() throws TimeoutException {
    Application application = deploy();

    application.getTargets().getFirst().addLabel("os", "windows");

    assertThat(application.getTargets().getFirst().getLabels()).containsEntry("os", "linux");
  }

  @Test
  void failsToDeployOnAnErrorOfTheConfig() throws IOException {
    edit("cloudeko.yaml", "    strip: 1\n    url:\n      select:\n        - when: {os: linux, arch: x64}\n"
        + "          value: https://github.com/adoptium",
        "    strip: one\n    url:\n      select:\n"
            + "        - when: {os: linux, arch: x64}\n          value: https://github.com/adoptium");

    assertThat(catchThrowable(this::deploy)).isInstanceOf(ConfigException.class).hasMessage(project.resolve(
        "cloudeko.yaml") + ":32:12: artifacts.java.strip: Instance type string is invalid. Expected integer.");
  }

  @Test
  void failsToDeployOnAValuesFileThatIsNotValid() throws IOException {
    append("staging.vars.yaml", "colour: red\n");

    assertThat(catchThrowable(this::deploy)).isInstanceOf(ConfigException.class).hasMessageEndingWith(
        "staging.vars.yaml:2:9: the variable colour is not declared in variables.");
  }

  @Test
  void failsToDeployWithoutCloudekoYaml() throws IOException {
    java.nio.file.Files.delete(project.resolve("cloudeko.yaml"));

    assertThat(catchThrowable(this::deploy)).isInstanceOf(FileSystemException.class);
  }

  @Test
  void deploysTheEngineThatItCreatesWithoutCallingAService() throws TimeoutException {
    Engine engine = Engine.create(options());

    vertx.deployVerticle(engine).await(TIMEOUT);

    assertThat(engine.getApplication().getSchema().getJsonObject("properties").fieldNames()).contains("artifacts",
        "builds", "files", "secrets", "workloads");
  }

  @Test
  void failsToDeployWithoutAProviderOfASection() {
    providers.remove("secrets");

    assertThat(catchThrowable(this::deploy)).isInstanceOf(ConfigException.class).hasMessageEndingWith(
        "cloudeko.yaml:27:5: the section secrets is not one the engine knows.");
  }

  @Test
  void failsToDeployWhenTwoProvidersOwnASection() {
    Engine engine = new EngineImpl(options(), (vertx, clients, application, environment) -> List.of(providers.get(
        "files"), new FakeProvider("files", calls)));

    assertThat(catchThrowable(() -> vertx.deployVerticle(engine).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("Two providers own the section files.");
  }

  @Test
  void validatesEveryEnvironmentForEveryTarget() throws TimeoutException, IOException {
    Application application = deploy();

    application.validate().await(TIMEOUT);
    edit("staging.vars.yaml", "units: metric", "units: metric\nmemory: ${var.nothing}");
    assertThat(catchThrowable(() -> application.validate().await(TIMEOUT))).isInstanceOf(ConfigException.class)
        .hasMessageEndingWith("staging.vars.yaml:2:9: ${var.nothing}: the variable nothing is not declared in "
            + "variables.");
  }

  @Test
  void givesEachEnvironmentItsNameModeTargetAndFolder() throws TimeoutException {
    Application application = deploy();

    Environment dev = application.environment("dev");
    Environment production = application.environment("production");

    assertThat(dev.getName()).isEqualTo("dev");
    assertThat(dev.getMode()).isEqualTo(EnvironmentMode.LIVE);
    assertThat(production.getMode()).isEqualTo(EnvironmentMode.IMMUTABLE);
    assertThat(dev.getTarget().getLabels()).containsEntry("env", "dev").containsKeys("os", "arch");
    assertThat(dev.getTarget().toString()).isEqualTo(machine().replace("}", ", env=dev}"));
    assertThat(dev.getFolder()).isEqualTo(project.toString());
    assertThat(dev.getBundle()).isNull();
    assertThat(application.environment("dev")).isSameAs(dev);
  }

  @Test
  void failsOnAnEnvironmentThatIsNotDeclared() throws TimeoutException {
    Application application = deploy();

    assertThat(catchThrowable(() -> application.environment("qa"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("environments of cloudeko.yaml has no environment qa.");
  }

  @Test
  void failsOnAWorkloadOrSecretThatIsNotDeclared() throws TimeoutException {
    Environment dev = environment("dev");

    assertThat(dev.workloads().get("weather").getName()).isEqualTo("weather");
    assertThat(catchThrowable(() -> dev.workloads().get("wether"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("workloads of cloudeko.yaml has no workload wether for the target " + dev.getTarget() + ".");
    assertThat(catchThrowable(() -> dev.secrets().set("token", Buffer.buffer("a")))).isInstanceOf(
        IllegalArgumentException.class).hasMessage("secrets of cloudeko.yaml has no secret token.");
    assertThat(catchThrowable(() -> dev.secrets().delete("token"))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("secrets of cloudeko.yaml has no secret token.");
  }

  @Test
  void failsOnAWorkloadThatIsNotForTheTarget() throws TimeoutException, IOException {
    edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    compatible_with: {env: [production]}\n"
        + "    run: always\n");

    Application application = deploy();

    assertThat(application.environment("production").workloads().get("proxy").getName()).isEqualTo("proxy");
    assertThat(catchThrowable(() -> application.environment("dev").workloads().get("proxy"))).isInstanceOf(
        IllegalArgumentException.class);
  }

  @Test
  void leavesLockAndBundleToLaterSteps() throws TimeoutException {
    Application application = deploy();

    assertThat(catchThrowable(() -> application.lock().await(TIMEOUT))).isInstanceOf(
        UnsupportedOperationException.class);
    assertThat(catchThrowable(() -> application.bundle(new Target(), "dist").await(TIMEOUT))).isInstanceOf(
        UnsupportedOperationException.class);
  }
}
