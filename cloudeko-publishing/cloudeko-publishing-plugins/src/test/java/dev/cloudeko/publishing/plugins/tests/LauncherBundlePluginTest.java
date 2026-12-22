package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.model.Project;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.PathSource;
import dev.cloudeko.publishing.plugins.LauncherBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class LauncherBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final LauncherBundlePlugin plugin = new LauncherBundlePlugin();
  private final Project project = new Project().setName("weather").setVersion("1.0.0");
  private Path folder;
  private ContentDigest digest;
  private TestDistribution distribution;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) {
    this.folder = folder;
    digest = ContentDigest.create(vertx);
    distribution = new TestDistribution(folder.resolve("dist"));
    TestEnvironment environment = new TestEnvironment(folder.resolve("project").toString());
    String bundle = folder.resolve("bundle").toString();
    context = BundleContext.create(vertx, project, environment, new Target().addLabel("os", "linux"),
        distribution.getFolder(), bundle);
  }

  @Test
  void generatesFirst() {
    assertThat(plugin.getName()).isEqualTo("launchers");
    assertThat(plugin.getStage()).isEqualTo(BundleStage.GENERATE);
    assertThat(plugin.getOrder()).isEqualTo(100);
  }

  @Test
  void addsBothLaunchersOfTheDistribution() throws IOException, TimeoutException {
    distribution.write("");

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("cloudeko", "cloudeko.ps1");
    assertThat(context.getEntries()).allSatisfy(entry -> {
      Path launcher = Path.of(distribution.getFolder(), entry.path());
      assertThat(entry.source()).isEqualTo(new PathSource(launcher.toString()));
      assertThat(entry.digest()).isEqualTo(digest.digest(Buffer.buffer(Files.readAllBytes(launcher))));
    });
  }

  @Test
  void addsBothLaunchersForEveryTarget() throws IOException, TimeoutException {
    distribution.write(".exe");
    Target target = new Target().addLabel("os", "windows");
    BundleContext windows = BundleContext.create(context.getVertx(), project, context.getEnvironment(),
        target, distribution.getFolder(), context.getFolder());

    plugin.apply(windows).await(TIMEOUT);

    assertThat(windows.getEntries()).extracting(BundleEntry::path).containsExactly("cloudeko", "cloudeko.ps1");
  }

  @Test
  void failsWhenALauncherIsMissing() throws IOException {
    distribution.write("");
    Files.delete(folder.resolve("dist/cloudeko.ps1"));

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining("cloudeko.ps1");
    assertThat(context.getEntries()).isEmpty();
  }
}
