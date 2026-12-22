package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.PathSource;
import dev.cloudeko.publishing.plugins.ProjectFileBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class ProjectFileBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final ProjectFileBundlePlugin plugin = new ProjectFileBundlePlugin();
  private final Project project = new Project().setName("weather").setVersion("1.0.0")
      .add(new Resource(new ResourceAddress("artifacts.weather")));
  private Path projectFolder;
  private ContentDigest digest;
  private TestEnvironment environment;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) throws IOException {
    projectFolder = Files.createDirectories(folder.resolve("project"));
    digest = ContentDigest.create(vertx);
    environment = new TestEnvironment(projectFolder.toString());
    context = BundleContext.create(vertx, project, environment, new Target().addLabel("os", "linux"),
        folder.resolve("dist").toString(), folder.resolve("bundle").toString());
  }

  @Test
  void resolvesAfterTheBuildOutputs() {
    assertThat(plugin.getName()).isEqualTo("project-files");
    assertThat(plugin.getStage()).isEqualTo(BundleStage.RESOLVE);
    assertThat(plugin.getOrder()).isEqualTo(300);
  }

  @Test
  void addsTheFilesTheProjectWasReadFrom() throws IOException, TimeoutException {
    Files.writeString(projectFolder.resolve("cloudeko.yaml"), "name: weather\n");
    Files.writeString(projectFolder.resolve("production.vars.yaml"), "weather-version: 1.0.0\n");
    Files.writeString(projectFolder.resolve("cloudeko.lock"), "{}\n");
    project.addFile("cloudeko.yaml").addFile("production.vars.yaml").addFile("cloudeko.lock");
    environment.putFiles("artifacts.weather", Map.of());

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("cloudeko.yaml",
        "production.vars.yaml", "cloudeko.lock");
    assertThat(context.getEntries()).allSatisfy(entry -> {
      Path file = projectFolder.resolve(entry.path());
      assertThat(entry.source()).isEqualTo(new PathSource(file.toString()));
      assertThat(entry.digest()).isEqualTo(digest.digest(Buffer.buffer(Files.readAllBytes(file))));
    });
  }

  @Test
  void addsEachPathArtifactButNoDownload() throws IOException, TimeoutException {
    Path config = Files.createDirectories(projectFolder.resolve("weather/config"));
    Files.writeString(config.resolve("application.properties"), "port=8080\n");
    environment.putFiles("artifacts.weather", Map.of("weather/config", config.toString(), "artifacts/sha256/" + "9f2c"
        .repeat(16), "/cache/9f2c"));

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).singleElement().satisfies(entry -> {
      assertThat(entry.path()).isEqualTo("weather/config");
      assertThat(entry.source()).isEqualTo(new PathSource(config.toString()));
      assertThat(entry.digest()).isEqualTo(digest.digest(config.toString()).await(TIMEOUT));
    });
  }

  @Test
  void addsNothingForAProjectWithoutFilesOrPathArtifacts() throws TimeoutException {
    environment.putFiles("artifacts.weather", Map.of());

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsWhenAProjectFileIsMissing() {
    project.addFile("cloudeko.lock");
    environment.putFiles("artifacts.weather", Map.of());

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining("cloudeko.lock");
    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsWhenTheStateDoesNotHoldAnArtifact() throws IOException {
    Files.writeString(projectFolder.resolve("cloudeko.yaml"), "name: weather\n");
    project.addFile("cloudeko.yaml");

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("artifacts.weather is not a resource in the state of the environment, so it has no files.");
    assertThat(context.getEntries()).isEmpty();
  }
}
