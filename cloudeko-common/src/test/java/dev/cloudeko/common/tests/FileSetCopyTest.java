package dev.cloudeko.common.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.FileSet;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class FileSetCopyTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private Path from;
  private Path to;
  private FileSet files;

  @BeforeEach
  void createFiles(Vertx vertx, @TempDir Path folder) throws IOException {
    from = folder.resolve("from");
    to = folder.resolve("to");
    files = FileSet.create(vertx);
    Files.createDirectories(from.resolve("lib/inner"));
    Files.writeString(from.resolve("app.jar"), "app");
    Files.writeString(from.resolve("lib/a.jar"), "a");
    Files.writeString(from.resolve("lib/inner/b.jar"), "b");
  }

  @Test
  void copiesEveryFileBelowAFolder() throws TimeoutException, IOException {
    files.copy(from.toString(), to.toString()).await(TIMEOUT);

    assertThat(files.list(to.toString(), List.of("**")).await(TIMEOUT)).containsExactly("app.jar", "lib/a.jar",
        "lib/inner/b.jar");
    assertThat(Files.readString(to.resolve("lib/inner/b.jar"))).isEqualTo("b");
  }

  @Test
  void copiesOneFileAndMakesItsFolders() throws TimeoutException, IOException {
    files.copy(from.resolve("app.jar").toString(), to.resolve("deep/copy.jar").toString()).await(TIMEOUT);

    assertThat(Files.readString(to.resolve("deep/copy.jar"))).isEqualTo("app");
  }

  @Test
  void keepsALinkAsALink() throws TimeoutException, IOException {
    Files.createSymbolicLink(from.resolve("lib/current.jar"), Path.of("a.jar"));

    files.copy(from.toString(), to.toString()).await(TIMEOUT);

    assertThat(Files.isSymbolicLink(to.resolve("lib/current.jar"))).isTrue();
    assertThat(Files.readSymbolicLink(to.resolve("lib/current.jar"))).isEqualTo(Path.of("a.jar"));
  }

  @Test
  void keepsALinkThatPointsNowhere() throws TimeoutException, IOException {
    Files.createSymbolicLink(from.resolve("dangling"), Path.of("missing"));

    files.copy(from.toString(), to.toString()).await(TIMEOUT);

    assertThat(Files.readSymbolicLink(to.resolve("dangling"))).isEqualTo(Path.of("missing"));
  }

  @Test
  void keepsALinkToAFolderWithoutCopyingItsFiles() throws TimeoutException, IOException {
    Files.createSymbolicLink(from.resolve("library"), Path.of("lib"));

    files.copy(from.toString(), to.toString()).await(TIMEOUT);

    assertThat(Files.isSymbolicLink(to.resolve("library"))).isTrue();
  }

  @Test
  void replacesAFileOfTheCopy() throws TimeoutException, IOException {
    Files.createDirectories(to.resolve("lib"));
    Files.writeString(to.resolve("lib/a.jar"), "older");

    files.copy(from.toString(), to.toString()).await(TIMEOUT);

    assertThat(Files.readString(to.resolve("lib/a.jar"))).isEqualTo("a");
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void makesFoldersThatCanBeWrittenWhenTheCopiedFolderCannot() throws TimeoutException, IOException {
    Files.setPosixFilePermissions(from.resolve("lib/inner"), PosixFilePermissions.fromString("r-xr-xr-x"));

    files.copy(from.toString(), to.toString()).await(TIMEOUT);

    assertThat(Files.isWritable(to.resolve("lib/inner"))).isTrue();
  }

  @Test
  void copiesTheChosenPathsOfAFolder() throws TimeoutException, IOException {
    files.copy(from.toString(), List.of("app.jar", "lib/inner/b.jar"), to.toString()).await(TIMEOUT);

    assertThat(files.list(to.toString(), List.of("**")).await(TIMEOUT)).containsExactly("app.jar",
        "lib/inner/b.jar");
    assertThat(Files.readString(to.resolve("lib/inner/b.jar"))).isEqualTo("b");
  }

  @Test
  void copiesNoPathsWithoutFailing() throws TimeoutException {
    files.copy(from.toString(), List.of(), to.toString()).await(TIMEOUT);

    assertThat(to).doesNotExist();
  }

  @Test
  void keepsALinkAmongTheChosenPathsAsALink() throws TimeoutException, IOException {
    Files.createSymbolicLink(from.resolve("current.jar"), Path.of("app.jar"));

    files.copy(from.toString(), List.of("current.jar"), to.toString()).await(TIMEOUT);

    assertThat(Files.readSymbolicLink(to.resolve("current.jar"))).isEqualTo(Path.of("app.jar"));
  }

  @Test
  void failsOnAChosenPathThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> files.copy(from.toString(), List.of("missing.jar"), to.toString())
        .await(TIMEOUT));

    assertThat(failure).isInstanceOf(NoSuchFileException.class).hasMessage(from.resolve("missing.jar").toString());
  }

  @Test
  void failsOnAFileThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> files.copy(from.resolve("missing.jar").toString(), to.toString())
        .await(TIMEOUT));

    assertThat(failure).isInstanceOf(NoSuchFileException.class);
  }
}
