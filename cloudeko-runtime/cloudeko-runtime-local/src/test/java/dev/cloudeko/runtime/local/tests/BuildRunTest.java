package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.runtime.local.BuildSpecification;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildRunTest {

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException {
    project = new BuildProject(vertx, folder, false).file("app/src/Main.txt", "one");
    specification = project.specification("").setInputs(List.of("src/**"));
  }

  private BuildSpecification runScript(String script) {
    return specification.setCommand(List.of("sh", "-c", "mkdir -p out; " + script));
  }

  @Nested
  class Log {

    @Test
    void holdsTheOutputAndTheErrorsOfItsCommand() throws TimeoutException, IOException {
      project.apply(runScript("echo built; echo warning >&2; echo made > out/main.txt"));

      assertThat(project.getEnvironmentFolder().resolve("builds/app.log")).hasContent("built\nwarning");
    }

    @Test
    void holdsOnlyItsLastRun() throws TimeoutException {
      project.apply(runScript("echo first; echo made > out/main.txt"), Map.of("command", "sha256:1"));

      project.apply(runScript("echo second; echo made > out/main.txt"), Map.of("command", "sha256:2"));

      assertThat(project.getEnvironmentFolder().resolve("builds/app.log")).hasContent("second");
    }
  }

  @Nested
  class Failure {

    @Test
    void namesTheExitCodeAndTheLogOfItsCommand() {
      Throwable failure = catchThrowable(() -> project.apply(runScript("echo broken; exit 3")));

      Path log = project.getEnvironmentFolder().resolve("builds/app.log");
      assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("builds.app failed: sh exited with "
          + "code 3. Its output is in " + log + ".");
      assertThat(log).hasContent("broken");
    }

    @Test
    void namesAProgramThatIsInNoFolder() {
      Throwable failure = catchThrowable(() -> project.apply(specification.setCommand(List.of("no-such-program"))));

      assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessageStartingWith(
          "The program no-such-program is in none of the folders ");
    }

    @Test
    void namesAProgramByAPathThatCannotRun() {
      Throwable failure = catchThrowable(() -> project.apply(specification.setCommand(List.of("/no/such/program"))));

      assertThat(failure).isInstanceOf(IOException.class).hasMessageStartingWith("/no/such/program cannot run in "
          + project.getFolder().resolve("app") + ": ");
    }
  }

  @Nested
  class SearchPath {

    @Test
    void findsItsProgramInItsFolders(@TempDir Path tools) throws TimeoutException, IOException {
      Path program = Files.writeString(tools.resolve("make-output"),
          "#!/bin/sh\nmkdir -p out\necho made > out/main.txt\n");
      program.toFile().setExecutable(true);

      project.apply(specification.setCommand(List.of("make-output")).setPath(List.of(tools.toString())));

      assertThat(project.read("app/out/main.txt")).isEqualTo("made\n");
    }

    @Test
    void putsItsFoldersBeforeThePathOfThisProcess() throws TimeoutException, IOException {
      project.apply(runScript("echo \"$PATH\" > out/path.txt").setPath(List.of("/opt/first", "/opt/second")));

      assertThat(project.read("app/out/path.txt")).isEqualTo("/opt/first" + File.pathSeparator + "/opt/second"
          + File.pathSeparator + System.getenv("PATH") + "\n");
    }
  }

  @Nested
  class Env {

    @Test
    void reachesItsCommand() throws TimeoutException, IOException {
      project.apply(runScript("echo \"$GREETING $TARGET\" > out/env.txt").setEnv(Map.of("GREETING", "hello",
          "TARGET", "world")));

      assertThat(project.read("app/out/env.txt")).isEqualTo("hello world\n");
    }

    @Test
    void keepsTheEnvironmentOfThisProcess() throws TimeoutException, IOException {
      project.apply(runScript("echo \"$HOME\" > out/home.txt").setEnv(Map.of("GREETING", "hello")));

      assertThat(project.read("app/out/home.txt")).isEqualTo(System.getenv("HOME") + "\n");
    }

    @Test
    void replacesAVariableOfThisProcess() throws TimeoutException, IOException {
      project.apply(runScript("echo \"$HOME\" > out/home.txt").setEnv(Map.of("HOME", "/elsewhere")));

      assertThat(project.read("app/out/home.txt")).isEqualTo("/elsewhere\n");
    }
  }
}
