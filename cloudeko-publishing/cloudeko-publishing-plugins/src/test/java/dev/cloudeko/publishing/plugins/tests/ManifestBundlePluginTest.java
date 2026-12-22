package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundleManifest;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.GeneratedSource;
import dev.cloudeko.publishing.PathSource;
import dev.cloudeko.publishing.plugins.ArtifactBundlePlugin;
import dev.cloudeko.publishing.plugins.ManifestBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class ManifestBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final String weather = "9f2c".repeat(16);
  private final ManifestBundlePlugin plugin = new ManifestBundlePlugin();
  private final Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64");
  private Path folder;
  private ContentDigest digest;
  private TestEnvironment environment;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) {
    this.folder = folder;
    digest = ContentDigest.create(vertx);
    environment = new TestEnvironment(folder.resolve("project").toString());
    context = BundleContext.create(vertx,
        new Project().setName("weather").setVersion("1.2.0").add(new Resource(new ResourceAddress("artifacts.weather"))),
        environment,
        target, folder.resolve("dist").toString(), folder.resolve("bundle").toString());
  }

  private BundleManifest readManifest() {
    BundleEntry manifest = context.getEntries().getLast();
    assertThat(manifest.path()).isEqualTo(BundleManifest.FILE);
    return new BundleManifest(((GeneratedSource) manifest.source()).content().toJsonObject());
  }

  @Test
  void generatesAfterEveryOtherEntry() {
    assertThat(plugin.getName()).isEqualTo("manifest");
    assertThat(plugin.getStage()).isEqualTo(BundleStage.GENERATE);
    assertThat(plugin.getOrder()).isEqualTo(1000);
  }

  @Test
  void namesTheApplicationItsVersionAndTheTarget() throws TimeoutException {
    plugin.apply(context).await(TIMEOUT);

    BundleManifest manifest = readManifest();
    assertThat(manifest.getApplication()).isEqualTo("weather");
    assertThat(manifest.getVersion()).isEqualTo("1.2.0");
    assertThat(manifest.getTarget()).isEqualTo(target.getLabels());
    assertThat(manifest.getFiles()).isEmpty();
  }

  @Test
  void listsEachFileWithItsDigestSortedByPath() throws IOException, TimeoutException {
    Path yaml = Files.writeString(Files.createDirectories(folder.resolve("project")).resolve("cloudeko.yaml"), "name");
    context.add(new BundleEntry("services.yaml", new PathSource(yaml.toString()), "sha256:01"));
    context.add(new BundleEntry("cloudeko", new GeneratedSource(Buffer.buffer("#!/bin/sh")), "sha256:02"));

    plugin.apply(context).await(TIMEOUT);

    assertThat(readManifest().getFiles()).containsExactly(entry("cloudeko", "sha256:02"), entry("services.yaml",
        "sha256:01"));
  }

  @Test
  void endsTheNameOfAFolderWithASlash() throws IOException, TimeoutException {
    Path dist = Files.createDirectories(folder.resolve("project/frontend/dist"));
    context.add(new BundleEntry("frontend/dist", new PathSource(dist.toString()), "sha256:03"));

    plugin.apply(context).await(TIMEOUT);

    assertThat(readManifest().getFiles()).containsExactly(entry("frontend/dist/", "sha256:03"));
  }

  @Test
  void namesTheDigestOfADownloadAfterItsFolder() throws IOException, TimeoutException {
    Path download = Files.createDirectories(folder.resolve("cache").resolve(weather));
    Files.writeString(download.resolve("weather.jar"), "weather classes");
    environment.putFiles("artifacts.weather", Map.of("artifacts/sha256/" + weather, download.toString()));
    new ArtifactBundlePlugin().apply(context).await(TIMEOUT);

    plugin.apply(context).await(TIMEOUT);

    assertThat(readManifest().getFiles()).containsExactly(entry("artifacts/sha256/" + weather + "/", "sha256:"
        + weather));
  }

  @Test
  void addsItselfWithTheDigestOfItsContentButDoesNotListItself() throws TimeoutException {
    context.add(new BundleEntry("cloudeko", new GeneratedSource(Buffer.buffer("#!/bin/sh")), "sha256:02"));

    plugin.apply(context).await(TIMEOUT);

    BundleEntry manifest = context.getEntries().getLast();
    Buffer content = ((GeneratedSource) manifest.source()).content();
    assertThat(manifest.digest()).isEqualTo(digest.digest(content));
    assertThat(content.toString()).endsWith("}\n");
    assertThat(readManifest().getFiles()).containsOnlyKeys("cloudeko");
  }

  @Test
  void failsWhenAFileOfAnEntryIsMissing() {
    context.add(new BundleEntry("cloudeko.lock", new PathSource(folder.resolve("project/cloudeko.lock").toString()),
        "sha256:04"));

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).hasMessageContaining("cloudeko.lock");
    assertThat(context.getEntries()).extracting(BundleEntry::path).containsExactly("cloudeko.lock");
  }

  @Test
  void failsWhenTheBundleAlreadyHoldsAManifest() {
    context.add(new BundleEntry(BundleManifest.FILE, new GeneratedSource(Buffer.buffer("{}")), "sha256:05"));

    assertThatThrownBy(() -> plugin.apply(context).await(TIMEOUT)).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The bundle already holds bundle.json.");
  }
}
