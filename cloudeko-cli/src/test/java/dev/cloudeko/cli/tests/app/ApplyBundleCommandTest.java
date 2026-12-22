package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class ApplyBundleCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private TestDistribution distribution;

  @BeforeEach
  void writeProject(ProjectFolder project, @TempDir Path folder) throws IOException {
    distribution = new TestDistribution(folder);
    new TestProject(project, "web").addEnvironment("production", "immutable");
  }

  private Path build(Console console, ProjectFolder project, ServiceDeployment services, Path output) {
    console.succeed(project, services, "build", "--target", "linux-x64", "--output", output.toString(),
        "--distribution", distribution.getFolder().toString());
    return output.resolve("hello-1.0.0-linux-x64");
  }

  private OrchestratorOptions runIn(Console console, ProjectFolder project, ServiceDeployment services,
      Path bundle) {
    return console.options(project, services).setProjectFolder(bundle.toString()).setDataFolder(bundle.resolve(
        "data").toString());
  }

  private void editManifest(Path bundle, String key, Object value) throws IOException {
    Path manifest = bundle.resolve("bundle.json");
    Files.writeString(manifest, new JsonObject(Files.readString(manifest)).put(key, value).encode());
  }

  @Test
  void appliesANewBundleInPlaceOfTheBundleItRuns(Console console, ProjectFolder project, ServiceDeployment services,
      @TempDir Path first, @TempDir Path second) throws TimeoutException {
    Path installed = build(console, project, services, first);
    project.edit("app/Server.java", "listening on", "serving on");
    Path next = build(console, project, services, second);
    OrchestratorOptions bundle = runIn(console, project, services, installed);
    console.input(TestProject.TOKEN);
    console.cloudeko(bundle, "secret", "set", "token", "--env", "production");
    console.cloudeko(bundle, "apply", "--env", "production");

    int exitCode = console.cloudeko(bundle, "apply", "--env", "production", "--bundle", next.toString());

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("  ~ artifacts.app\n", "  -/+ workloads.web").containsPattern(
        "\n  ok +workloads\\.web +replaced +\\d+\\.\\ds\n");
    assertThat(installed.resolve("app/Server.java")).hasSameTextualContentAs(project.getFolder().resolve(
        "app/Server.java"));
    assertThat(services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList()).filteredOn(process -> process.getId().equals("hello/production/web")).extracting(
            Process::getState)
        .containsExactly(ProcessState.PROCESS_STATE_RUNNING);
  }

  @Test
  void replacesTheLaunchersAndKeepsTheDataAndTheSameBinaries(Console console, ProjectFolder project,
      ServiceDeployment services, @TempDir Path first, @TempDir Path second) throws IOException {
    Path installed = build(console, project, services, first);
    Path next = build(console, project, services, second);
    for (String file : TestDistribution.FILES) {
      Files.writeString(installed.resolve(file), "the installed " + file);
    }
    Files.writeString(installed.resolve("data/kept.txt"), "kept");
    Files.writeString(installed.resolve("app/Old.java"), "class Old {}");
    OrchestratorOptions bundle = runIn(console, project, services, installed);
    console.input(TestProject.TOKEN);
    console.cloudeko(bundle, "secret", "set", "token", "--env", "production");

    int exitCode = console.cloudeko(bundle, "apply", "--env", "production", "--bundle", next.toString());

    assertThat(exitCode).isZero();
    for (String file : List.of("cloudeko", "cloudeko.ps1", "services.yaml")) {
      assertThat(installed.resolve(file)).hasSameTextualContentAs(next.resolve(file));
    }
    assertThat(installed.resolve("bin/cloudeko")).hasContent("the installed bin/cloudeko");
    assertThat(installed.resolve("bin.next")).doesNotExist();
    assertThat(installed.resolve("data/kept.txt")).hasContent("kept");
    assertThat(installed.resolve("app/Old.java")).doesNotExist();
    assertThat(installed.resolve("bundle.json")).hasSameTextualContentAs(next.resolve("bundle.json"));
  }

  @Test
  void stagesTheBinariesOfANewBundleThatHasOthersAndStopsTheWorkloads(Console console, ProjectFolder project,
      ServiceDeployment services, @TempDir Path first, @TempDir Path second) throws IOException, TimeoutException {
    Path installed = build(console, project, services, first);
    project.edit("app/Server.java", "listening on", "serving on");
    Path next = build(console, project, services, second);
    Files.writeString(next.resolve("bin/cloudeko"), "the new bin/cloudeko");
    Path manifest = next.resolve("bundle.json");
    JsonObject json = new JsonObject(Files.readString(manifest));
    json.getJsonObject("files").put("bin/cloudeko", "sha256:" + "0".repeat(64));
    Files.writeString(manifest, json.encode());
    OrchestratorOptions bundle = runIn(console, project, services, installed);
    console.input(TestProject.TOKEN);
    console.cloudeko(bundle, "secret", "set", "token", "--env", "production");
    console.cloudeko(bundle, "apply", "--env", "production");
    String state = Files.readString(installed.resolve("data/environments/production/state.json"));

    int exitCode = console.cloudeko(bundle, "apply", "--env", "production", "--bundle", next.toString());

    assertThat(exitCode).isZero();
    assertThat(console.output()).endsWith("Staged the binaries of " + next + " in bin.next, and stopped the "
        + "workloads of every environment. The launcher restarts the services with them, then applies.\n");
    assertThat(installed.resolve("bin.next/cloudeko")).hasContent("the new bin/cloudeko");
    assertThat(installed.resolve("bin/cloudeko")).hasContent("the file bin/cloudeko");
    assertThat(installed.resolve("app/Server.java")).content().contains("serving on");
    assertThat(installed.resolve("data/environments/production/state.json")).hasContent(state);
    assertThat(services.getSupervisor().listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT)
        .getProcessesList()).extracting(Process::getId).doesNotContain("hello/production/web");
  }

  @Test
  void replacesTheBinariesThatAnEarlierApplyStaged(Console console, ProjectFolder project, ServiceDeployment services,
      @TempDir Path first, @TempDir Path second) throws IOException {
    Path installed = build(console, project, services, first);
    Path next = build(console, project, services, second);
    Path manifest = next.resolve("bundle.json");
    JsonObject json = new JsonObject(Files.readString(manifest));
    json.getJsonObject("files").put("bin/cloudeko-kms", "sha256:" + "0".repeat(64));
    Files.writeString(manifest, json.encode());
    Files.createDirectories(installed.resolve("bin.next"));
    Files.writeString(installed.resolve("bin.next/stale"), "stale");

    int exitCode = console.cloudeko(runIn(console, project, services, installed), "apply", "--env", "production",
        "--bundle", next.toString());

    assertThat(exitCode).isZero();
    assertThat(installed.resolve("bin.next/stale")).doesNotExist();
    assertThat(installed.resolve("bin.next/cloudeko-kms")).hasContent("the file bin/cloudeko-kms");
  }

  @Test
  void refusesABundleOfAnotherApplication(Console console, ProjectFolder project, ServiceDeployment services,
      @TempDir Path first, @TempDir Path second) throws IOException {
    Path installed = build(console, project, services, first);
    Path next = build(console, project, services, second);
    editManifest(next, "application", "weather");

    int exitCode = console.cloudeko(runIn(console, project, services, installed), "apply", "--env", "production",
        "--bundle", next.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(next + " is a bundle of weather for {os=linux, arch=x64}, and this one runs "
        + "hello for {os=linux, arch=x64}.\n");
    assertThat(installed.resolve("bundle.json")).content().contains("\"application\" : \"hello\"");
  }

  @Test
  void refusesABundleForAnotherTarget(Console console, ProjectFolder project, ServiceDeployment services,
      @TempDir Path first, @TempDir Path second) throws IOException {
    Path installed = build(console, project, services, first);
    Path next = build(console, project, services, second);
    editManifest(next, "target", new JsonObject().put("os", "windows").put("arch", "x64"));

    int exitCode = console.cloudeko(runIn(console, project, services, installed), "apply", "--env", "production",
        "--bundle", next.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(next + " is a bundle of hello for {os=windows, arch=x64}, and this one runs "
        + "hello for {os=linux, arch=x64}.\n");
  }

  @Test
  void refusesAFolderThatIsNoBundle(Console console, ProjectFolder project, ServiceDeployment services,
      @TempDir Path first, @TempDir Path folder) throws IOException {
    Path installed = build(console, project, services, first);
    Files.writeString(folder.resolve("cloudeko.yaml"), "name: other\n");

    int exitCode = console.cloudeko(runIn(console, project, services, installed), "apply", "--env", "production",
        "--bundle", folder.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(folder + " is not a bundle: it has no bundle.json.\n");
    assertThat(installed.resolve("cloudeko.yaml")).hasSameTextualContentAs(project.getFolder().resolve(
        "cloudeko.yaml"));
  }

  @Test
  void refusesANewBundleOutsideABundle(Console console, ProjectFolder project, ServiceDeployment services,
      @TempDir Path first) {
    Path next = build(console, project, services, first);

    int exitCode = console.cloudeko(project, services, "apply", "--env", "dev", "--bundle", next.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(project.getFolder() + " is not a bundle, so a new bundle cannot replace it. "
        + "Run the launcher of a bundle.\n");
    assertThat(project.getFolder().resolve("bin")).doesNotExist();
  }
}
