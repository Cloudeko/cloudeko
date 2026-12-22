package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildPackTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException {
    project = new BuildProject(vertx, folder, false).file("app/src/Main.txt", "one")
        .file("app/out/main.txt", "one")
        .file("app/out/lib/util.txt", "util")
        .file("app/out/build.log", "log");
    specification = project.specification("true").setInputs(List.of("src/**"));
  }

  private Map<String, String> pack() throws TimeoutException {
    return project.getProvider().pack(new PackRequest<BuildSpecification, BuildStatus>().setAddress(BuildProject.APP)
        .setSpecification(specification)
        .setStatus(new BuildStatus().setDir(project.getFolder().resolve(specification.getDir()).normalize()
            .toString())))
        .await(TIMEOUT);
  }

  @Test
  void packsEachOutputAtItsPathInTheProject() throws TimeoutException {
    Map<String, String> entries = pack();

    Path app = project.getFolder().resolve("app");
    assertThat(entries).containsExactly(entry("app/out/build.log", app.resolve("out/build.log").toString()), entry(
        "app/out/lib/util.txt", app.resolve("out/lib/util.txt").toString()),
        entry("app/out/main.txt", app.resolve(
            "out/main.txt").toString()));
  }

  @Test
  void packsTheFilesOfItsEntryInTheCache() throws TimeoutException, IOException {
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt").setInputs(List.of(
        "src/**")).setOutputs(List.of("out/main.txt"));
    BuildStatus status = project.apply(specification);
    project.file("app/out/main.txt", "changed");

    Map<String, String> entries = project.getProvider().pack(new PackRequest<BuildSpecification, BuildStatus>()
        .setAddress(BuildProject.APP).setSpecification(specification).setStatus(status)).await(TIMEOUT);

    assertThat(entries).containsExactly(entry("app/out/main.txt", Path.of(status.getDir()).resolve("out/main.txt")
        .toString()));
    assertThat(Path.of(entries.get("app/out/main.txt"))).hasContent("one");
  }

  @Test
  void packsOnlyTheFilesThatItsGlobsChoose() throws TimeoutException {
    specification.setOutputs(List.of("out/**", "!**/*.log"));

    assertThat(pack()).containsOnlyKeys("app/out/lib/util.txt", "app/out/main.txt");
  }

  @Test
  void packsTheOutputsOfABuildInTheProjectFolder() throws TimeoutException, IOException {
    project.file("dist/app.jar", "jar");
    specification.setDir(".").setOutputs(List.of("dist/*.jar"));

    assertThat(pack()).containsExactly(entry("dist/app.jar", project.getFolder().resolve("dist/app.jar")
        .toString()));
  }

  @Test
  void packsWithoutRunningItsCommand() throws TimeoutException, IOException {
    pack();

    assertThat(project.countRuns()).isZero();
  }

  @Test
  void failsWhenAnOutputIsMissing() {
    specification.setOutputs(List.of("out/**", "dist/**"));

    Throwable failure = catchThrowable(this::pack);

    assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage("builds.app made no file for its "
        + "output dist/** in " + project.getFolder().resolve("app") + ".");
  }

  @Test
  void failsForAFolderOutsideTheProject() throws IOException {
    project.file("../outside/out/main.txt", "one");
    specification.setDir("../outside");

    Throwable failure = catchThrowable(this::pack);

    assertThat(failure).isInstanceOf(IllegalArgumentException.class).hasMessage("builds.app has its dir "
        + project.getFolder().resolveSibling("outside") + " outside the project folder, so a bundle cannot hold "
        + "its outputs.");
  }
}
