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
import dev.cloudeko.publishing.plugins.ServiceBundlePlugin;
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
class ServiceBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final ServiceBundlePlugin plugin = new ServiceBundlePlugin();
  private Vertx vertx;
  private Path folder;
  private TestDistribution distribution;

  @BeforeEach
  void createDistribution(Vertx vertx, @TempDir Path folder) {
    this.vertx = vertx;
    this.folder = folder;
    distribution = new TestDistribution(folder.resolve("dist"));
  }

  private BundleContext createContext(String os) {
    return BundleContext.create(vertx, new Project().setName("weather").setVersion("1.0.0"), new TestEnvironment(folder
        .resolve("project").toString()), new Target().addLabel("os", os).addLabel("arch", "x64"),
        distribution.getFolder(), folder.resolve("bundle").toString());
  }

  @Test
  void resolvesLast() {
    assertThat(plugin.getName()).isEqualTo("services");
    assertThat(plugin.getStage()).isEqualTo(BundleStage.RESOLVE);
    assertThat(plugin.getOrder()).isEqualTo(400);
  }

  @Test
  void addsTheBinariesAndServicesYamlOfTheDistribution() throws IOException, TimeoutException {
    distribution.write("");
    BundleContext context = createContext("linux");
    ContentDigest digest = ContentDigest.create(vertx);

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("bin/cloudeko",
        "bin/cloudeko-supervisor", "bin/cloudeko-artifacts", "bin/cloudeko-kms", "services.yaml");
    assertThat(context.getEntries()).allSatisfy(entry -> {
      Path file = Path.of(distribution.getFolder(), entry.path());
      assertThat(entry.source()).isEqualTo(new PathSource(file.toString()));
      assertThat(entry.digest()).isEqualTo(digest.digest(Buffer.buffer(Files.readAllBytes(file))));
    });
  }

  @Test
  void addsTheExeOfEachBinaryForWindows() throws IOException, TimeoutException {
    distribution.write(".exe");
    BundleContext context = createContext("windows");

    plugin.apply(context).await(TIMEOUT);

    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("bin/cloudeko.exe",
        "bin/cloudeko-supervisor.exe", "bin/cloudeko-artifacts.exe", "bin/cloudeko-kms.exe", "services.yaml");
  }

  @Test
  void failsWhenABinaryIsMissing() throws IOException {
    distribution.write("");
    Files.delete(folder.resolve("dist/bin/cloudeko-kms"));
    BundleContext context = createContext("linux");

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining("cloudeko-kms");
    assertThat(context.getEntries()).isEmpty();
  }

  @Test
  void failsForWindowsWhenTheDistributionHasNoExe() throws IOException {
    distribution.write("");
    BundleContext context = createContext("windows");

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(NoSuchFileException.class)
        .hasMessageContaining(".exe");
  }
}
