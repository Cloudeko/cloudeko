package dev.cloudeko.common.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.ContentDigest;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class ContentDigestTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final String EMPTY = "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

  private Path folder;
  private ContentDigest digest;

  @BeforeEach
  void createFiles(Vertx vertx, @TempDir Path folder) throws IOException {
    this.folder = folder;
    digest = ContentDigest.create(vertx);
    Files.createDirectories(folder.resolve("lib"));
    Files.writeString(folder.resolve("b.txt"), "b");
    Files.writeString(folder.resolve("a.txt"), "a");
    Files.writeString(folder.resolve("lib/c.txt"), "c");
  }

  private String line(String path, String content) {
    return path + "\0" + digest.digest(Buffer.buffer(content)) + "\n";
  }

  @Test
  void digestsContentAsSha256InLowercaseHexadecimal() {
    assertThat(digest.digest(Buffer.buffer("hello"))).isEqualTo(
        "sha256:2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824");
  }

  @Test
  void digestsNoContent() {
    assertThat(digest.digest(Buffer.buffer())).isEqualTo(EMPTY);
  }

  @Test
  void digestsAFileAsItsContent() throws TimeoutException {
    assertThat(digest.digest(folder.resolve("a.txt").toString()).await(TIMEOUT)).isEqualTo(digest.digest(Buffer
        .buffer("a")));
  }

  @Test
  void digestsAFileLargerThanOneRead() throws TimeoutException, IOException {
    byte[] content = new byte[200_000];
    for (int index = 0; index < content.length; index++) {
      content[index] = (byte) index;
    }
    Files.write(folder.resolve("large.bin"), content);

    String large = digest.digest(folder.resolve("large.bin").toString()).await(TIMEOUT);

    assertThat(large).isEqualTo(digest.digest(Buffer.buffer(content)));
  }

  @Test
  void digestsAnEmptyFile() throws TimeoutException, IOException {
    Files.createFile(folder.resolve("empty"));

    assertThat(digest.digest(folder.resolve("empty").toString()).await(TIMEOUT)).isEqualTo(EMPTY);
  }

  @Test
  void digestsAFolderAsALineForEachFileSortedByPath() throws TimeoutException {
    String expected = digest.digest(Buffer.buffer(line("a.txt", "a") + line("b.txt", "b") + line("lib/c.txt", "c")));

    assertThat(digest.digest(folder.toString()).await(TIMEOUT)).isEqualTo(expected);
  }

  @Test
  void digestsAnEmptyFolderAsNoContent(@TempDir Path empty) throws TimeoutException {
    assertThat(digest.digest(empty.toString()).await(TIMEOUT)).isEqualTo(EMPTY);
  }

  @Test
  void digestsALinkAsThePathItPointsTo() throws TimeoutException, IOException {
    Files.createSymbolicLink(folder.resolve("link"), Path.of("a.txt"));

    assertThat(digest.digest(folder.resolve("link").toString()).await(TIMEOUT)).isEqualTo(digest.digest(Buffer
        .buffer("a.txt")));
  }

  @Test
  void digestsALinkInAFolderAsThePathItPointsTo() throws TimeoutException, IOException {
    Files.delete(folder.resolve("b.txt"));
    Files.delete(folder.resolve("lib/c.txt"));
    Files.createSymbolicLink(folder.resolve("lib/link"), Path.of("../missing"));

    String expected = digest.digest(Buffer.buffer(line("a.txt", "a") + line("lib/link", "../missing")));

    assertThat(digest.digest(folder.toString()).await(TIMEOUT)).isEqualTo(expected);
  }

  @Test
  void digestsALinkToAFolderWithoutItsFiles(@TempDir Path other) throws TimeoutException, IOException {
    Files.createSymbolicLink(other.resolve("lib"), folder.resolve("lib"));

    String expected = digest.digest(Buffer.buffer(line("lib", folder.resolve("lib").toString())));

    assertThat(digest.digest(other.toString()).await(TIMEOUT)).isEqualTo(expected);
  }

  @Test
  void changesWhenAFileChanges() throws TimeoutException, IOException {
    String before = digest.digest(folder.toString()).await(TIMEOUT);

    Files.writeString(folder.resolve("lib/c.txt"), "changed");

    assertThat(digest.digest(folder.toString()).await(TIMEOUT)).isNotEqualTo(before);
  }

  @Test
  void changesWhenAFileIsRenamed() throws TimeoutException, IOException {
    String before = digest.digest(folder.toString()).await(TIMEOUT);

    Files.move(folder.resolve("lib/c.txt"), folder.resolve("lib/d.txt"));

    assertThat(digest.digest(folder.toString()).await(TIMEOUT)).isNotEqualTo(before);
  }

  @Test
  void digestsTheChosenPathsOfAFolderInTheirOrder() throws TimeoutException {
    String expected = digest.digest(Buffer.buffer(line("lib/c.txt", "c") + line("a.txt", "a")));

    assertThat(digest.digest(folder.toString(), List.of("lib/c.txt", "a.txt")).await(TIMEOUT)).isEqualTo(expected);
  }

  @Test
  void digestsEveryPathOfAFolderAsTheFolder() throws TimeoutException {
    String chosen = digest.digest(folder.toString(), List.of("a.txt", "b.txt", "lib/c.txt")).await(TIMEOUT);

    assertThat(chosen).isEqualTo(digest.digest(folder.toString()).await(TIMEOUT));
  }

  @Test
  void digestsNoChosenPathsAsNoContent() throws TimeoutException {
    assertThat(digest.digest(folder.toString(), List.of()).await(TIMEOUT)).isEqualTo(EMPTY);
  }

  @Test
  void failsOnAFileThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> digest.digest(folder.resolve("missing").toString()).await(TIMEOUT));

    assertThat(failure).isInstanceOf(NoSuchFileException.class).hasMessage(folder.resolve("missing").toString());
  }

  @Test
  void failsOnAChosenPathThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> digest.digest(folder.toString(), List.of("a.txt", "missing")).await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(NoSuchFileException.class).hasMessage(folder.resolve("missing").toString());
  }
}
