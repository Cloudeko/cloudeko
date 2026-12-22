package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class BuildCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  @TempDir
  private Path output;

  private TestDistribution distribution;

  @BeforeEach
  void writeDistribution(@TempDir Path folder) throws IOException {
    distribution = new TestDistribution(folder);
  }

  private int build(Console console, ProjectFolder project, ServiceDeployment services, String... arguments) {
    List<String> line = new ArrayList<>(List.of("build", "--target", "linux-x64", "--output", output.toString(),
        "--distribution", distribution.getFolder().toString()));
    line.addAll(List.of(arguments));
    return console.cloudeko(project, services, line.toArray(String[]::new));
  }

  @Test
  void writesABundleFolderWithTheLaunchersAndBinariesOfTheDistribution(Console console, ProjectFolder project,
      ServiceDeployment services) throws IOException {
    new TestProject(project, "web");
    Path bundle = output.resolve("hello-1.0.0-linux-x64");

    int exitCode = build(console, project, services);

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  + artifacts.app\n").endsWith("Built the bundle " + bundle + ".\n")
        .doesNotContain("workloads.web");
    for (String file : TestDistribution.FILES) {
      assertThat(bundle.resolve(file)).hasContent("the file " + file);
    }
    assertThat(bundle.resolve("cloudeko.yaml")).hasSameTextualContentAs(project.getFolder().resolve("cloudeko.yaml"));
    assertThat(bundle.resolve("dev.vars.yaml")).exists();
    assertThat(bundle.resolve("app/Server.java")).exists();
    assertThat(bundle.resolve("data")).isEmptyDirectory();
    assertThat(console.error()).isEmpty();
  }

  @Test
  void writesTheManifestWithTheApplicationTheTargetAndTheDigestOfEachFile(Console console, ProjectFolder project,
      ServiceDeployment services) throws IOException {
    new TestProject(project, "web");

    build(console, project, services);

    JsonObject manifest = new JsonObject(Files.readString(output.resolve("hello-1.0.0-linux-x64/bundle.json")));
    assertThat(manifest.getString("application")).isEqualTo("hello");
    assertThat(manifest.getString("version")).isEqualTo("1.0.0");
    assertThat(manifest.getJsonObject("target").getMap()).isEqualTo(Map.of("os", "linux",
        "arch", "x64"));
    assertThat(manifest.getJsonObject("files").fieldNames()).contains("app/", "cloudeko.yaml", "dev.vars.yaml",
        "bin/cloudeko", "bin/cloudeko-kms", "services.yaml", "cloudeko", "cloudeko.ps1");
    assertThat(manifest.getJsonObject("files").getMap().values()).allSatisfy(digest -> assertThat(digest).asString()
        .matches("sha256:[0-9a-f]{64}"));
  }

  @Test
  void packsTheBundleFolderIntoAnArchiveBesideIt(Console console, ProjectFolder project, ServiceDeployment services)
      throws IOException {
    new TestProject(project, "web");

    build(console, project, services);

    try (InputStream archive = new GZIPInputStream(Files.newInputStream(output.resolve(
        "hello-1.0.0-linux-x64.tar.gz")))) {
      assertThat(new String(archive.readNBytes(100), StandardCharsets.UTF_8)).startsWith("hello-1.0.0-linux-x64/");
    }
  }

  @Test
  void putsTheOutputsOfEachBuildAtTheirPath(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "hello");

    int exitCode = build(console, project, services);

    assertThat(exitCode).isZero();
    assertThat(console.output()).containsPattern("\n  ok +builds\\.version +created +\\d+\\.\\ds\n")
        .doesNotContain("workloads.");
    assertThat(output.resolve("hello-1.0.0-linux-x64/build/out.txt")).hasContent("1.0");
  }

  @Test
  void putsTheFilesOfAUrlArtifactUnderItsSha256(Vertx vertx, Console console, ProjectFolder project,
      ServiceDeployment services) throws TimeoutException {
    int port = vertx.createHttpServer().requestHandler(request -> request.response().end(Buffer.buffer("tool")))
        .listen(0, "127.0.0.1").await(TIMEOUT).actualPort();
    new TestProject(project, "web").addArtifact("tool", "http://127.0.0.1:" + port + "/tool.txt");
    console.succeed(project, services, "lock");
    String digest = new JsonObject(project.read("cloudeko.lock")).getString("http://127.0.0.1:" + port + "/tool.txt");

    build(console, project, services);

    assertThat(output.resolve("hello-1.0.0-linux-x64/artifacts/sha256/" + digest.substring("sha256:".length())
        + "/tool.txt")).hasContent("tool");
    assertThat(output.resolve("hello-1.0.0-linux-x64/cloudeko.lock")).hasSameTextualContentAs(project.getFolder()
        .resolve("cloudeko.lock"));
  }

  @Test
  void failsWithoutTheDistribution(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "build", "--target", "linux-x64", "--output", output
        .toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The command line has no --distribution, the folder of the launchers and "
        + "binaries that a bundle runs with. The launcher sets it.\n");
    assertThat(output).isEmptyDirectory();
  }

  @Test
  void failsWhenTheDistributionHasNoBinaryOfAService(Console console, ProjectFolder project,
      ServiceDeployment services) throws IOException {
    new TestProject(project, "web");
    Files.delete(distribution.getFolder().resolve("bin/cloudeko-kms"));

    int exitCode = build(console, project, services);

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains(distribution.getFolder().resolve("bin/cloudeko-kms").toString());
    assertThat(output.resolve("hello-1.0.0-linux-x64")).doesNotExist();
  }

  @Test
  void failsOnATargetTheProjectDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "build", "--target", "linux-riscv", "--output", output
        .toString(), "--distribution", distribution.getFolder().toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("The project has no target linux-riscv.\n");
  }

  @Test
  void failsOnATargetOtherThanThisMachine(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "build", "--target", "windows-arm64", "--output", output
        .toString(), "--distribution", distribution.getFolder().toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith("cloudeko build makes a bundle for the target of this machine, ")
        .endsWith(", and was asked for {os=windows, arch=arm64}.\n");
    assertThat(output).isEmptyDirectory();
  }

  @Test
  void refusesAnImmutableEnvironment(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").addEnvironment("production", "immutable");

    int exitCode = build(console, project, services, "--env", "production");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("cloudeko build runs the builds of a live environment, and production is "
        + "immutable.\n");
    assertThat(output).isEmptyDirectory();
  }
}
