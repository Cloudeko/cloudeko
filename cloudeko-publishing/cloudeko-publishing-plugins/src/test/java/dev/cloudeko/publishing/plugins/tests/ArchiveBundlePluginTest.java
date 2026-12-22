package dev.cloudeko.publishing.plugins.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.model.Project;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleStage;
import dev.cloudeko.publishing.plugins.ArchiveBundlePlugin;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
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
@EnabledOnOs({ OS.LINUX, OS.MAC })
class ArchiveBundlePluginTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final ArchiveBundlePlugin writer = new ArchiveBundlePlugin();
  private final Project project = new Project().setName("weather").setVersion("1.0.0");
  private final Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64");
  private Path folder;
  private Path bundle;
  private Path unpacked;
  private BundleContext context;

  @BeforeEach
  void writeBundle(Vertx vertx, @TempDir Path folder) throws IOException {
    this.folder = folder;
    bundle = Files.createDirectories(folder.resolve("weather-1.0.0-linux-x64"));
    unpacked = Files.createDirectories(folder.resolve("unpacked"));
    Files.createDirectories(bundle.resolve("data"));
    writeFile("bin/cloudeko", "binary cloudeko", "rwxr-xr-x");
    writeFile("cloudeko.yaml", "name: weather\n", "rw-r--r--");
    writeFile("services.yaml", "services: []\n", "rw-------");
    Files.createSymbolicLink(bundle.resolve("bin/current"), Path.of("cloudeko"));
    TestEnvironment environment = new TestEnvironment(folder.resolve("project").toString());
    String distribution = folder.resolve("dist").toString();
    context = BundleContext.create(vertx, project, environment, target, distribution, bundle.toString());
  }

  private void writeFile(String path, String content, String permissions) throws IOException {
    Path file = bundle.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(permissions));
  }

  private List<String> runTar(String... arguments) throws IOException, InterruptedException {
    Process process = new ProcessBuilder(Stream.concat(Stream.of("tar"), Stream.of(arguments)).toList()).directory(
        folder.toFile()).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes());
    assertThat(process.waitFor()).as(output).isZero();
    return output.lines().toList();
  }

  private String findLine(List<String> lines, String name) {
    return lines.stream().filter(line -> line.endsWith(" " + name) || line.contains(" " + name + " -> ")).findFirst()
        .orElseThrow();
  }

  @Test
  void writesLast() {
    assertThat(writer.getName()).isEqualTo("archive");
    assertThat(writer.getStage()).isEqualTo(BundleStage.WRITE);
    assertThat(writer.getOrder()).isEqualTo(200);
  }

  @Test
  void packsTheFolderAsTarGzNextToItWithTheFolderOnTop() throws IOException, InterruptedException,
      TimeoutException {
    writer.apply(context).await(TIMEOUT);

    assertThat(folder.resolve("weather-1.0.0-linux-x64.zip")).doesNotExist();
    assertThat(runTar("-tzf", "weather-1.0.0-linux-x64.tar.gz")).containsExactly("weather-1.0.0-linux-x64/",
        "weather-1.0.0-linux-x64/bin/", "weather-1.0.0-linux-x64/bin/cloudeko", "weather-1.0.0-linux-x64/bin/current",
        "weather-1.0.0-linux-x64/cloudeko.yaml", "weather-1.0.0-linux-x64/data/",
        "weather-1.0.0-linux-x64/services.yaml");
  }

  @Test
  void keepsTheModeOfEachFile() throws IOException, InterruptedException, TimeoutException {
    writer.apply(context).await(TIMEOUT);

    List<String> lines = runTar("-tvzf", "weather-1.0.0-linux-x64.tar.gz");
    assertThat(findLine(lines, "weather-1.0.0-linux-x64/bin/cloudeko")).startsWith("-rwxr-xr-x");
    assertThat(findLine(lines, "weather-1.0.0-linux-x64/cloudeko.yaml")).startsWith("-rw-r--r--");
    assertThat(findLine(lines, "weather-1.0.0-linux-x64/services.yaml")).startsWith("-rw-------");
    assertThat(findLine(lines, "weather-1.0.0-linux-x64/data/")).startsWith("d");
  }

  @Test
  void unpacksWithTheContentAndAnExecutableStaysExecutable() throws IOException, InterruptedException,
      TimeoutException {
    writer.apply(context).await(TIMEOUT);

    runTar("-xzf", "weather-1.0.0-linux-x64.tar.gz", "-C", unpacked.toString());

    Path copy = unpacked.resolve("weather-1.0.0-linux-x64");
    assertThat(copy.resolve("cloudeko.yaml")).hasContent("name: weather\n");
    assertThat(copy.resolve("bin/cloudeko")).hasContent("binary cloudeko");
    assertThat(Files.isExecutable(copy.resolve("bin/cloudeko"))).as("bin/cloudeko is executable").isTrue();
    assertThat(Files.isExecutable(copy.resolve("cloudeko.yaml"))).as("cloudeko.yaml is executable").isFalse();
    assertThat(copy.resolve("data")).isEmptyDirectory();
  }

  @Test
  void keepsASymbolicLinkAsALink() throws IOException, InterruptedException, TimeoutException {
    writer.apply(context).await(TIMEOUT);

    List<String> lines = runTar("-tvzf", "weather-1.0.0-linux-x64.tar.gz");
    runTar("-xzf", "weather-1.0.0-linux-x64.tar.gz", "-C", unpacked.toString());

    assertThat(findLine(lines, "weather-1.0.0-linux-x64/bin/current")).startsWith("l").endsWith(
        "weather-1.0.0-linux-x64/bin/current -> cloudeko");
    assertThat(Files.readSymbolicLink(unpacked.resolve("weather-1.0.0-linux-x64/bin/current"))).isEqualTo(Path.of(
        "cloudeko"));
  }

  @Test
  void writesANameOfExactlyOneHundredBytesInItsHeader() throws IOException, InterruptedException, TimeoutException {
    String name = "weather-1.0.0-linux-x64/" + "n".repeat(100 - "weather-1.0.0-linux-x64/".length());
    writeFile(name.substring("weather-1.0.0-linux-x64/".length()), "exactly", "rw-r--r--");

    writer.apply(context).await(TIMEOUT);

    assertThat(runTar("-tzf", "weather-1.0.0-linux-x64.tar.gz")).contains(name);
  }

  @Test
  void writesANameOverOneHundredBytesInAnExtendedHeader() throws IOException, InterruptedException,
      TimeoutException {
    String path = "weather/target/" + "classes/".repeat(12) + "Forecast.class";
    writeFile(path, "forecast", "rw-r--r--");

    writer.apply(context).await(TIMEOUT);
    List<String> names = runTar("-tzf", "weather-1.0.0-linux-x64.tar.gz");
    runTar("-xzf", "weather-1.0.0-linux-x64.tar.gz", "-C", unpacked.toString());

    assertThat(("weather-1.0.0-linux-x64/" + path).length()).isGreaterThan(100);
    assertThat(names).contains("weather-1.0.0-linux-x64/" + path).noneMatch(name -> name.contains("PaxHeader"));
    assertThat(unpacked.resolve("weather-1.0.0-linux-x64").resolve(path)).hasContent("forecast");
  }

  @Test
  void writesALinkTargetOverOneHundredBytesInAnExtendedHeader() throws IOException, InterruptedException,
      TimeoutException {
    String target = "../" + "lib/".repeat(30) + "weather.jar";
    Files.createSymbolicLink(bundle.resolve("bin/weather.jar"), Path.of(target));

    writer.apply(context).await(TIMEOUT);
    runTar("-xzf", "weather-1.0.0-linux-x64.tar.gz", "-C", unpacked.toString());

    assertThat(Files.readSymbolicLink(unpacked.resolve("weather-1.0.0-linux-x64/bin/weather.jar"))).isEqualTo(Path
        .of(target));
  }

  @Test
  void replacesAnArchiveOfTheSameName() throws IOException, InterruptedException, TimeoutException {
    Files.writeString(folder.resolve("weather-1.0.0-linux-x64.tar.gz"), "an older archive");

    writer.apply(context).await(TIMEOUT);

    assertThat(runTar("-tzf", "weather-1.0.0-linux-x64.tar.gz")).contains("weather-1.0.0-linux-x64/cloudeko.yaml");
  }

  @Test
  void failsWhenTheFolderWasNotWritten(Vertx vertx) {
    String unwritten = folder.resolve("weather-2.0.0-linux-x64").toString();
    BundleContext missing = BundleContext.create(vertx, project, context.getEnvironment(), target, context
        .getDistributionFolder(), unwritten);

    assertThatThrownBy(() -> writer.apply(missing).await(TIMEOUT)).isInstanceOf(NoSuchFileException.class);
  }
}
