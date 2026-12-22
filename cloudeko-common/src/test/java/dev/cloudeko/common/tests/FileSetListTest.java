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
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class FileSetListTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private Path folder;
  private FileSet files;

  @BeforeEach
  void createFiles(Vertx vertx, @TempDir Path folder) throws IOException {
    this.folder = folder;
    files = FileSet.create(vertx);
    for (String path : List.of("pom.xml", "src/main/App.java", "src/test/AppTest.java", "target/app.jar")) {
      Files.createDirectories(folder.resolve(path).getParent());
      Files.writeString(folder.resolve(path), path);
    }
  }

  @Test
  void listsTheFilesThatTheGlobsChooseRelativeToTheFolderAndSorted() throws TimeoutException {
    List<String> listed = files.list(folder.toString(), List.of("target/**", "src/**", "!**/*Test.java")).await(
        TIMEOUT);

    assertThat(listed).containsExactly("src/main/App.java", "target/app.jar");
  }

  @Test
  void listsEveryFileBelowTheFolder() throws TimeoutException {
    List<String> listed = files.list(folder.toString(), List.of("**")).await(TIMEOUT);

    assertThat(listed).containsExactly("pom.xml", "src/main/App.java", "src/test/AppTest.java", "target/app.jar");
  }

  @Test
  void listsNoFolders() throws TimeoutException, IOException {
    Files.createDirectories(folder.resolve("empty/inner"));

    List<String> listed = files.list(folder.toString(), List.of("empty/**", "empty")).await(TIMEOUT);

    assertThat(listed).isEmpty();
  }

  @Test
  void listsALinkToAFileAsAFileOfItsOwnName() throws TimeoutException, IOException {
    Files.createSymbolicLink(folder.resolve("link.xml"), Path.of("pom.xml"));

    List<String> listed = files.list(folder.toString(), List.of("*.xml")).await(TIMEOUT);

    assertThat(listed).containsExactly("link.xml", "pom.xml");
  }

  @Test
  void listsALinkToAFolderAsAFileWithoutTheFilesItPointsTo() throws TimeoutException, IOException {
    Files.createSymbolicLink(folder.resolve("sources"), Path.of("src"));

    List<String> listed = files.list(folder.toString(), List.of("sources", "sources/**")).await(TIMEOUT);

    assertThat(listed).containsExactly("sources");
  }

  @Test
  void listsALinkThatPointsNowhere() throws TimeoutException, IOException {
    Files.createSymbolicLink(folder.resolve("dangling"), Path.of("missing"));

    List<String> listed = files.list(folder.toString(), List.of("dangling")).await(TIMEOUT);

    assertThat(listed).containsExactly("dangling");
  }

  @Test
  void listsNothingInAnEmptyFolder(@TempDir Path empty) throws TimeoutException {
    assertThat(files.list(empty.toString(), List.of("**")).await(TIMEOUT)).isEmpty();
  }

  @Test
  void failsOnAFolderThatDoesNotExist() {
    Throwable failure = catchThrowable(() -> files.list(folder.resolve("missing").toString(), List.of("**")).await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(NoSuchFileException.class).hasMessage(folder.resolve("missing").toString());
  }
}
