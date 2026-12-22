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
import dev.cloudeko.publishing.plugins.BuildOutputBundlePlugin;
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
class BuildOutputBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final BuildOutputBundlePlugin plugin = new BuildOutputBundlePlugin();
  private Path projectFolder;
  private ContentDigest digest;
  private TestEnvironment environment;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) throws IOException {
    projectFolder = Files.createDirectories(folder.resolve("project"));
    digest = ContentDigest.create(vertx);
    environment = new TestEnvironment(projectFolder.toString());
    Project project = new Project().setName("weather").setVersion("1.0.0")
        .add(new Resource(new ResourceAddress("builds.weather")));
    Target target = new Target().addLabel("os", "linux");
    context = BundleContext.create(vertx, project, environment, target, folder.resolve("dist").toString(),
        folder.resolve("bundle").toString());
  }

  @Test
  void resolvesAfterTheArtifacts() {
    assertThat(plugin.getName()).isEqualTo("build-outputs");
    assertThat(plugin.getStage()).isEqualTo(BundleStage.RESOLVE);
    assertThat(plugin.getOrder()).isEqualTo(200);
  }

  @Test
  void addsAnOutputFileAtItsPathWithTheDigestOfItsContent() throws IOException, TimeoutException {
    Path jar = Files.createDirectories(projectFolder.resolve("weather/target")).resolve("weather.jar");
    Files.writeString(jar, "weather classes");
    environment.putFiles("builds.weather", Map.of("weather/target/weather.jar", jar.toString()));

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).containsExactly(new BundleEntry("weather/target/weather.jar", new PathSource(jar
        .toString()), digest.digest(Buffer.buffer("weather classes"))));
  }

  @Test
  void addsAnOutputFolderWithTheDigestOfEveryFileBelowIt() throws IOException, TimeoutException {
    Path dist = Files.createDirectories(projectFolder.resolve("frontend/dist/assets"));
    Files.writeString(dist.resolve("app.js"), "console.log('weather')");
    Files.writeString(dist.getParent().resolve("index.html"), "<html></html>");
    environment.putFiles("builds.weather", Map.of("frontend/dist", dist.getParent().toString()));

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).singleElement().satisfies(entry -> {
      assertThat(entry.path()).isEqualTo("frontend/dist");
      assertThat(entry.digest()).isEqualTo(digest.digest(dist.getParent().toString()).await(TIMEOUT));
    });
  }

  @Test
  void addsNothingWithoutBuilds() throws TimeoutException {
    environment.putFiles("builds.weather", Map.of());

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsWhenAnOutputIsMissing() {
    environment.putFiles("builds.weather",
        Map.of("weather/target/weather.jar", projectFolder.resolve("weather/target/weather.jar")
            .toString()));

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(NoSuchFileException.class);
    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsWhenTheStateDoesNotHoldABuild() {
    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("builds.weather is not a resource in the state of the environment, so it has no files.");
  }
}
