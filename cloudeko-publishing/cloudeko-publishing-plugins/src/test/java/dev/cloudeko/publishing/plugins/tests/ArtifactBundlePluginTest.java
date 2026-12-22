package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.PathSource;
import dev.cloudeko.publishing.plugins.ArtifactBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class ArtifactBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final String weather = "9f2c".repeat(16);
  private final String frontend = "41ab".repeat(16);
  private final ArtifactBundlePlugin plugin = new ArtifactBundlePlugin();
  private TestEnvironment environment;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) {
    environment = new TestEnvironment(folder.resolve("project").toString());
    Project project = new Project().setName("weather").setVersion("1.0.0")
        .add(new Resource(new ResourceAddress("artifacts.weather")));
    Target target = new Target().addLabel("os", "linux");
    context = BundleContext.create(vertx, project, environment, target, folder.resolve("dist").toString(),
        folder.resolve("bundle").toString());
  }

  @Test
  void resolvesFirst() {
    assertThat(plugin.getName()).isEqualTo("artifacts");
    assertThat(plugin.getStage()).isEqualTo(BundleStage.RESOLVE);
    assertThat(plugin.getOrder()).isEqualTo(100);
  }

  @Test
  void addsEachDownloadAsAFolderNamedAfterItsDigest() throws TimeoutException {
    environment.putFiles("artifacts.weather", Map.of("artifacts/sha256/" + weather, "/cache/" + weather,
        "artifacts/sha256/" + frontend, "/cache/" + frontend));

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactlyInAnyOrder("artifacts/sha256/"
        + weather, "artifacts/sha256/" + frontend);
    assertThat(context.getEntries()).allSatisfy(entry -> {
      String hex = entry.path().substring("artifacts/sha256/".length());
      assertThat(entry.source()).isEqualTo(new PathSource("/cache/" + hex));
      assertThat(entry.digest()).isEqualTo("sha256:" + hex);
    });
  }

  @Test
  void leavesPathArtifactsOut() throws TimeoutException {
    environment.putFiles("artifacts.weather", Map.of("artifacts/sha256/" + weather, "/cache/" + weather, "frontend/dist",
        "/project/frontend/dist", "artifacts/weather.jar", "/project/artifacts/weather.jar"));

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("artifacts/sha256/" + weather);
  }

  @Test
  void addsNothingWhenNothingIsDownloaded() throws TimeoutException {
    environment.putFiles("artifacts.weather", Map.of());

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsWhenTheStateDoesNotHoldAnArtifact() {
    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("artifacts.weather is not a resource in the state of the environment, so it has no files.");
    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsWhenTheBundleAlreadyHoldsTheFolder() {
    environment.putFiles("artifacts.weather", Map.of("artifacts/sha256/" + weather, "/cache/" + weather));
    context.add(new BundleEntry("artifacts/sha256/" + weather, new PathSource("/elsewhere"), "sha256:" + weather));

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The bundle already holds artifacts/sha256/" + weather + ".");
  }
}
