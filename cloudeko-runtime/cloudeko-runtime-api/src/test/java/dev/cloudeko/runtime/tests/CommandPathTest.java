package dev.cloudeko.runtime.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.runtime.CommandPath;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class CommandPathTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private CommandPath commandPath;
  private Path first;
  private Path second;

  @BeforeEach
  void createFolders(Vertx vertx, @TempDir Path folder) throws IOException {
    commandPath = new CommandPath(vertx);
    first = Files.createDirectories(folder.resolve("first"));
    second = Files.createDirectories(folder.resolve("second"));
  }

  private Path writeProgram(Path folder, String name, boolean isExecutable) throws IOException {
    Path program = Files.writeString(folder.resolve(name), "#!/bin/sh\n");
    program.toFile().setExecutable(isExecutable);
    return program;
  }

  @Nested
  class Variable {

    @Test
    void putsTheFoldersBeforeThePathOfThisProcess() {
      String variable = commandPath.getVariable(List.of(first.toString(), second.toString()));

      assertThat(variable).isEqualTo(first + File.pathSeparator + second + File.pathSeparator + System.getenv(
          "PATH"));
    }

    @Test
    void isThePathOfThisProcessWithoutFolders() {
      assertThat(commandPath.getVariable(List.of())).isEqualTo(System.getenv("PATH"));
    }
  }

  @Nested
  class Find {

    @Test
    void findsAProgramInAFolder() throws IOException, TimeoutException {
      Path program = writeProgram(second, "tool", true);

      String found = commandPath.find("tool", List.of(first.toString(), second.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program.toString());
    }

    @Test
    void prefersTheFirstFolderThatHasTheProgram() throws IOException, TimeoutException {
      Path program = writeProgram(first, "tool", true);
      writeProgram(second, "tool", true);

      String found = commandPath.find("tool", List.of(first.toString(), second.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program.toString());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void findsAProgramOnThePathOfThisProcess() throws TimeoutException {
      String found = commandPath.find("sh", List.of(first.toString())).await(TIMEOUT);

      assertThat(Path.of(found)).isAbsolute().isExecutable().hasFileName("sh");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void prefersItsFoldersToThePathOfThisProcess() throws IOException, TimeoutException {
      Path program = writeProgram(first, "sh", true);

      String found = commandPath.find("sh", List.of(first.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program.toString());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void skipsAFileThatCannotRun() throws IOException, TimeoutException {
      writeProgram(first, "tool", false);
      Path program = writeProgram(second, "tool", true);

      String found = commandPath.find("tool", List.of(first.toString(), second.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program.toString());
    }

    @Test
    void skipsAnEmptyFolder() throws IOException, TimeoutException {
      Path program = writeProgram(second, "tool", true);

      String found = commandPath.find("tool", List.of("", second.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program.toString());
    }

    @Test
    void failsWhenNoFolderHasTheProgram() {
      List<String> folders = List.of(first.toString(), second.toString());

      Throwable failure = catchThrowable(() -> commandPath.find("no-such-program", folders).await(TIMEOUT));

      assertThat(failure).isInstanceOf(FileNotFoundException.class).hasMessage(
          "The program no-such-program is in none of the folders " + commandPath.getVariable(folders) + ".");
    }

    @Test
    void doesNotLookUpAProgramByItsAbsolutePath() throws TimeoutException {
      String program = first.resolve("missing").toString();

      String found = commandPath.find(program, List.of(second.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program);
    }

    @Test
    void makesAProgramByARelativePathAbsolute() throws TimeoutException {
      String found = commandPath.find("bin/tool", List.of(first.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(Path.of("bin/tool").toAbsolutePath().toString());
    }

    @Test
    @EnabledOnOs({ OS.LINUX, OS.MAC })
    void looksUpOnlyTheExactNameOutsideWindows() throws IOException {
      writeProgram(first, "tool.exe", true);
      writeProgram(first, "tool.sh", true);

      Throwable failure = catchThrowable(() -> commandPath.find("tool", List.of(first.toString())).await(TIMEOUT));

      assertThat(failure).isInstanceOf(FileNotFoundException.class);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void looksUpANameWithoutAnExtensionWithTheExtensionsOfWindows() throws IOException, TimeoutException {
      writeProgram(first, "tool.bat", true);
      Path program = writeProgram(first, "tool.cmd", true);

      String found = commandPath.find("tool", List.of(first.toString())).await(TIMEOUT);

      assertThat(found).isEqualTo(program.toString());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void looksUpANameWithAnExtensionAsItIsOnWindows() throws IOException {
      writeProgram(first, "tool.v2.exe", true);

      Throwable failure = catchThrowable(() -> commandPath.find("tool.v2", List.of(first.toString())).await(
          TIMEOUT));

      assertThat(failure).isInstanceOf(FileNotFoundException.class);
    }
  }
}
