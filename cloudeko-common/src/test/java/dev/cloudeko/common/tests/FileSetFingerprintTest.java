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
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class FileSetFingerprintTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> paths = List.of("a.txt", "lib/b.txt");
  private Path folder;
  private FileSet files;

  @BeforeEach
  void createFiles(Vertx vertx, @TempDir Path folder) throws IOException {
    this.folder = folder;
    files = FileSet.create(vertx);
    Files.createDirectories(folder.resolve("lib"));
    Files.writeString(folder.resolve("a.txt"), "a");
    Files.writeString(folder.resolve("lib/b.txt"), "b");
  }

  @Test
  void isTheSha256InHexadecimal() throws TimeoutException {
    assertThat(files.fingerprint(folder.toString(), paths).await(TIMEOUT)).matches("sha256:[0-9a-f]{64}");
  }

  @Test
  void staysTheSameWhileNoFileChanges() throws TimeoutException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    assertThat(files.fingerprint(folder.toString(), paths).await(TIMEOUT)).isEqualTo(fingerprint);
  }

  @Test
  void changesWhenAFileIsAdded() throws TimeoutException, IOException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    Files.writeString(folder.resolve("c.txt"), "c");
    String added = files.fingerprint(folder.toString(), List.of("a.txt", "lib/b.txt", "c.txt")).await(TIMEOUT);

    assertThat(added).isNotEqualTo(fingerprint);
  }

  @Test
  void changesWhenAFileIsRemoved() throws TimeoutException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    String removed = files.fingerprint(folder.toString(), List.of("a.txt")).await(TIMEOUT);

    assertThat(removed).isNotEqualTo(fingerprint);
  }

  @Test
  void changesWhenAFileChangesItsSize() throws TimeoutException, IOException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    FileTime time = Files.getLastModifiedTime(folder.resolve("a.txt"));
    Files.writeString(folder.resolve("a.txt"), "longer");
    Files.setLastModifiedTime(folder.resolve("a.txt"), time);

    assertThat(files.fingerprint(folder.toString(), paths).await(TIMEOUT)).isNotEqualTo(fingerprint);
  }

  @Test
  void changesWhenAFileChangesItsTime() throws TimeoutException, IOException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    Files.setLastModifiedTime(folder.resolve("a.txt"), FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));

    assertThat(files.fingerprint(folder.toString(), paths).await(TIMEOUT)).isNotEqualTo(fingerprint);
  }

  @Test
  void missesAWriteThatKeepsTheSizeAndTheTime() throws TimeoutException, IOException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    FileTime time = Files.getLastModifiedTime(folder.resolve("a.txt"));
    Files.writeString(folder.resolve("a.txt"), "z");
    Files.setLastModifiedTime(folder.resolve("a.txt"), time);

    assertThat(files.fingerprint(folder.toString(), paths).await(TIMEOUT)).isEqualTo(fingerprint);
  }

  @Test
  void changesWithTheOrderOfThePaths() throws TimeoutException {
    String fingerprint = files.fingerprint(folder.toString(), paths).await(TIMEOUT);

    assertThat(files.fingerprint(folder.toString(), paths.reversed()).await(TIMEOUT)).isNotEqualTo(fingerprint);
  }

  @Test
  void changesWithTheNameOfAFile() throws TimeoutException, IOException {
    String fingerprint = files.fingerprint(folder.toString(), List.of("a.txt")).await(TIMEOUT);

    Files.move(folder.resolve("a.txt"), folder.resolve("renamed.txt"));

    assertThat(files.fingerprint(folder.toString(), List.of("renamed.txt")).await(TIMEOUT)).isNotEqualTo(
        fingerprint);
  }

  @Test
  void readsALinkWithoutFollowingIt() throws TimeoutException, IOException {
    Files.createSymbolicLink(folder.resolve("dangling"), Path.of("missing"));

    assertThat(files.fingerprint(folder.toString(), List.of("dangling")).await(TIMEOUT)).startsWith("sha256:");
  }

  @Test
  void isTheSameForNoPathsInAnyFolder(@TempDir Path other) throws TimeoutException {
    String fingerprint = files.fingerprint(folder.toString(), List.of()).await(TIMEOUT);

    assertThat(files.fingerprint(other.toString(), List.of()).await(TIMEOUT)).isEqualTo(fingerprint);
  }

  @Test
  void failsOnAFileThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> files.fingerprint(folder.toString(), List.of("missing.txt")).await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(NoSuchFileException.class).hasMessage(folder.resolve("missing.txt").toString());
  }
}
