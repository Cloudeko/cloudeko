package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleManifest;
import dev.cloudeko.publishing.BundlePipeline;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
@EnabledOnOs({ OS.LINUX, OS.MAC })
class DefaultPipelineTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final String weather = "9f2c".repeat(16);
  private Path folder;
  private Path bundle;
  private TestEnvironment environment;
  private BundleContext context;
  private BundlePipeline pipeline;

  @BeforeEach
  void writeProject(Vertx vertx, @TempDir Path folder) throws IOException {
    this.folder = folder;
    Path project = Files.createDirectories(folder.resolve("project"));
    Files.writeString(project.resolve("cloudeko.yaml"), "name: weather\n");
    Files.writeString(project.resolve("cloudeko.lock"), "{}\n");
    Files.writeString(project.resolve("production.vars.yaml"), "weather-version: 1.0.0\n");
    Path jar = Files.createDirectories(project.resolve("weather/target")).resolve("weather.jar");
    Files.writeString(jar, "weather classes");
    Path config = Files.createDirectories(project.resolve("weather/config"));
    Files.writeString(config.resolve("application.properties"), "port=8080\n");
    Path download = Files.createDirectories(folder.resolve("cache").resolve(weather));
    Files.writeString(download.resolve("frontend.js"), "console.log('weather')");
    TestDistribution distribution = new TestDistribution(folder.resolve("dist")).write("");
    environment = new TestEnvironment(project.toString()).putFiles("artifacts.weather", Map.of("artifacts/sha256/" + weather,
        download.toString(), "weather/config", config.toString())).putFiles("builds.weather", Map.of(
            "weather/target/weather.jar", jar.toString()));
    bundle = folder.resolve("weather-1.0.0-linux-x64");
    Project weatherProject = new Project().setName("weather").setVersion("1.0.0").addFile("cloudeko.yaml").addFile(
        "production.vars.yaml").addFile("cloudeko.lock").add(new Resource(new ResourceAddress("artifacts.weather")))
        .add(new Resource(new ResourceAddress("builds.weather")));
    context = BundleContext.create(vertx, weatherProject, environment, new Target().addLabel("os",
        "linux").addLabel("arch", "x64"), distribution.getFolder(), bundle.toString());
    pipeline = BundlePipeline.create(vertx);
  }

  private List<String> listFiles() throws IOException {
    try (Stream<Path> paths = Files.walk(bundle)) {
      return paths.filter(path -> !Files.isDirectory(path)).map(path -> bundle.relativize(path).toString()).sorted()
          .toList();
    }
  }

  @Test
  void writesTheBundleFolder() throws IOException, TimeoutException {
    pipeline.run(context).await(TIMEOUT);

    assertThat(listFiles()).containsExactly("artifacts/sha256/" + weather + "/frontend.js", "bin/cloudeko",
        "bin/cloudeko-artifacts", "bin/cloudeko-kms", "bin/cloudeko-supervisor", "bundle.json", "cloudeko",
        "cloudeko.lock", "cloudeko.ps1", "cloudeko.yaml", "production.vars.yaml", "services.yaml",
        "weather/config/application.properties", "weather/target/weather.jar");
    assertThat(bundle.resolve("data")).isEmptyDirectory();
    assertThat(Files.isExecutable(bundle.resolve("cloudeko"))).as("the launcher is executable").isTrue();
  }

  @Test
  void listsEveryEntryButItselfInTheManifest() throws IOException, TimeoutException {
    pipeline.run(context).await(TIMEOUT);

    BundleManifest manifest = new BundleManifest(new JsonObject(Files.readString(bundle.resolve(BundleManifest.FILE))));
    assertThat(manifest.getApplication()).isEqualTo("weather");
    assertThat(manifest.getVersion()).isEqualTo("1.0.0");
    assertThat(manifest.getTarget()).isEqualTo(context.getTarget().getLabels());
    assertThat(manifest.getFiles()).containsOnlyKeys("artifacts/sha256/" + weather + "/", "bin/cloudeko",
        "bin/cloudeko-artifacts", "bin/cloudeko-kms", "bin/cloudeko-supervisor", "cloudeko", "cloudeko.lock",
        "cloudeko.ps1", "cloudeko.yaml", "production.vars.yaml", "services.yaml", "weather/config/",
        "weather/target/weather.jar").containsEntry("artifacts/sha256/" + weather + "/", "sha256:" + weather);
  }

  @Test
  void packsTheFolderNextToIt() throws TimeoutException {
    pipeline.run(context).await(TIMEOUT);

    assertThat(folder.resolve("weather-1.0.0-linux-x64.tar.gz")).isNotEmptyFile();
  }

  @Test
  void writesNothingWhenAPluginBeforeTheWriteFails() throws IOException {
    Files.delete(folder.resolve("dist/services.yaml"));

    assertThatThrownBy(() -> pipeline.run(context).await(TIMEOUT)).isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("The bundle plugin services failed: ").hasMessageContaining("services.yaml");
    assertThat(bundle).doesNotExist();
    assertThat(folder.resolve("weather-1.0.0-linux-x64.tar.gz")).doesNotExist();
  }
}
