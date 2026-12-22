package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildOutputsTest {

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException {
    project = new BuildProject(vertx, folder, false).file("app/src/Main.txt", "one");
    specification = project.specification("mkdir -p out/deep lib; echo a > out/a.txt; echo b > out/deep/b.txt; "
        + "echo log > out/build.log; echo jar > lib/app.jar").setInputs(List.of("src/**"));
  }

  @Test
  void digestsEveryFileThatItsGlobsChoose() throws TimeoutException {
    BuildStatus status = project.apply(specification.setOutputs(List.of("out/**", "lib/*.jar")));

    assertThat(status.getDigest()).isEqualTo(project.digest("app", List.of("lib/app.jar", "out/a.txt",
        "out/build.log", "out/deep/b.txt")));
  }

  @Test
  void takesTheFilesOfANegatedGlobOut() throws TimeoutException {
    BuildStatus status = project.apply(specification.setOutputs(List.of("out/**", "!**/*.log")));

    assertThat(status.getDigest()).isEqualTo(project.digest("app", List.of("out/a.txt", "out/deep/b.txt")));
  }

  @Test
  void failsWhenAGlobChoosesNoFile() {
    Throwable failure = catchThrowable(() -> project.apply(specification.setOutputs(List.of("out/**",
        "dist/**"))));

    assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage("builds.app made no file for its "
        + "output dist/** in " + project.getFolder().resolve("app") + ".");
  }

  @Test
  void failsWhenItsCommandEndsWellButMakesNoFile() throws IOException {
    Throwable failure = catchThrowable(() -> project.apply(specification.setCommand(List.of("sh", "-c", "true"))));

    assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage("builds.app made no file for its "
        + "output out/** in " + project.getFolder().resolve("app") + ".");
    assertThat(project.getEnvironmentFolder().resolve("builds/app.log")).exists();
  }

  @Test
  void failsWhenAGlobChoosesOnlyFilesThatANegatedGlobTakesOut() {
    Throwable failure = catchThrowable(() -> project.apply(specification.setOutputs(List.of("out/*.log",
        "!**/*.log"))));

    assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage("builds.app made no file for its "
        + "output out/*.log in " + project.getFolder().resolve("app") + ".");
  }

  @Test
  void choosesNoFolder() throws TimeoutException {
    BuildStatus status = project.apply(specification.setOutputs(List.of("out/*")));

    assertThat(status.getDigest()).isEqualTo(project.digest("app", List.of("out/a.txt", "out/build.log")));
  }
}
