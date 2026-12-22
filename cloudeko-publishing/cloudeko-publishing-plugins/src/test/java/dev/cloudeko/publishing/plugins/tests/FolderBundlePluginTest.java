package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.model.Project;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleEntry;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.GeneratedSource;
import dev.cloudeko.publishing.PathSource;
import dev.cloudeko.publishing.plugins.FolderBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class FolderBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final FolderBundlePlugin writer = new FolderBundlePlugin();
  private Path project;
  private Path bundle;
  private BundleContext context;

  @BeforeEach
  void createContext(Vertx vertx, @TempDir Path folder) throws IOException {
    project = Files.createDirectories(folder.resolve("project"));
    bundle = folder.resolve("weather-1.0.0-linux-x64");
    context = BundleContext.create(vertx, new Project().setName("weather").setVersion("1.0.0"), new TestEnvironment(
        project.toString()), new Target().addLabel("os", "linux"), folder.resolve("dist").toString(),
        bundle.toString());
  }

  private List<String> listFiles() throws IOException {
    try (Stream<Path> paths = Files.walk(bundle)) {
      return paths.map(path -> bundle.relativize(path).toString()).filter(path -> !path.isEmpty()).sorted().toList();
    }
  }

  @Test
  void writesFirst() {
    assertThat(writer.getName()).isEqualTo("folder");
    assertThat(writer.getStage()).isEqualTo(BundleStage.WRITE);
    assertThat(writer.getOrder()).isEqualTo(100);
  }

  @Test
  void writesAFileAtItsPath() throws IOException, TimeoutException {
    Path jar = Files.writeString(Files.createDirectories(project.resolve("weather/target")).resolve("weather.jar"),
        "weather classes");
    context.add(new BundleEntry("weather/target/weather.jar", new PathSource(jar.toString()), "sha256:01"));

    writer.apply(context).await(TIMEOUT);

    assertThat(bundle.resolve("weather/target/weather.jar")).hasContent("weather classes");
  }

  @Test
  void writesAFolderWithEveryFileBelowIt() throws IOException, TimeoutException {
    Path dist = Files.createDirectories(project.resolve("frontend/dist/assets"));
    Files.writeString(dist.resolve("app.js"), "console.log('weather')");
    Files.writeString(dist.getParent().resolve("index.html"), "<html></html>");
    context.add(new BundleEntry("frontend/dist", new PathSource(dist.getParent().toString()), "sha256:02"));

    writer.apply(context).await(TIMEOUT);

    assertThat(bundle.resolve("frontend/dist/assets/app.js")).hasContent("console.log('weather')");
    assertThat(bundle.resolve("frontend/dist/index.html")).hasContent("<html></html>");
  }

  @Test
  void writesGeneratedContentAndTheFoldersAboveIt() throws TimeoutException {
    context.add(new BundleEntry("config/bundle.json", new GeneratedSource(Buffer.buffer("{}\n")), "sha256:03"));

    writer.apply(context).await(TIMEOUT);

    assertThat(bundle.resolve("config/bundle.json")).hasContent("{}\n");
  }

  @Test
  void makesAnEmptyDataFolder() throws IOException, TimeoutException {
    writer.apply(context).await(TIMEOUT);

    assertThat(bundle.resolve("data")).isEmptyDirectory();
    assertThat(listFiles()).containsExactly("data");
  }

  @Test
  void replacesAFolderOfTheSameName() throws IOException, TimeoutException {
    Files.createDirectories(bundle.resolve("data/state"));
    Files.writeString(bundle.resolve("stale.txt"), "from an older bundle");
    Files.writeString(bundle.resolve("data/state/state.json"), "{}");
    context.add(new BundleEntry("cloudeko", new GeneratedSource(Buffer.buffer("#!/bin/sh")), "sha256:04"));

    writer.apply(context).await(TIMEOUT);

    assertThat(listFiles()).containsExactly("cloudeko", "data");
  }

  @Test
  @EnabledOnOs({ OS.LINUX, OS.MAC })
  void keepsAnExecutableExecutableAndASymbolicLinkALink() throws IOException, TimeoutException {
    Path bin = Files.createDirectories(project.resolve("bin"));
    Files.writeString(bin.resolve("weather"), "#!/bin/sh\n");
    Files.setPosixFilePermissions(bin.resolve("weather"), PosixFilePermissions.fromString("rwxr-xr-x"));
    Files.createSymbolicLink(bin.resolve("current"), Path.of("weather"));
    context.add(new BundleEntry("bin", new PathSource(bin.toString()), "sha256:05"));

    writer.apply(context).await(TIMEOUT);

    assertThat(Files.isExecutable(bundle.resolve("bin/weather"))).as("bin/weather is executable").isTrue();
    assertThat(Files.readSymbolicLink(bundle.resolve("bin/current"))).isEqualTo(Path.of("weather"));
  }

  @Test
  void failsWhenTheSourceOfAnEntryIsMissing() {
    context.add(new BundleEntry("cloudeko.lock", new PathSource(project.resolve("cloudeko.lock").toString()),
        "sha256:06"));

    assertThatThrownBy(() -> writer.apply(context).await(TIMEOUT)).hasMessageContaining("cloudeko.lock");
  }
}
