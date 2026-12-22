package dev.cloudeko.common.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.JsonFile;
import io.vertx.core.Vertx;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class JsonFileTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final JsonObject state = new JsonObject().put("name", "weather").put("versions", new JsonArray().add(
      "1.1.0").add("1.2.0")).put("installed", new JsonObject().put("version", "1.2.0"));
  private Vertx vertx;
  private Path folder;
  private JsonFile file;

  @BeforeEach
  void createFile(Vertx vertx, @TempDir Path folder) {
    this.vertx = vertx;
    this.folder = folder;
    file = JsonFile.create(vertx, folder.resolve("state.json").toString());
  }

  @Test
  void hasItsPath() {
    assertThat(file.getPath()).isEqualTo(folder.resolve("state.json").toString());
  }

  @Test
  void readsNullWithoutAFile() throws TimeoutException {
    assertThat(file.read().await(TIMEOUT)).isNull();
  }

  @Test
  void readsTheObjectItWrote() throws TimeoutException {
    file.write(state).await(TIMEOUT);

    assertThat(file.read().await(TIMEOUT)).isEqualTo(state);
  }

  @Test
  void writesTheObjectPrettyPrintedWithANewLineAtTheEnd() throws TimeoutException, IOException {
    file.write(state).await(TIMEOUT);

    assertThat(Files.readString(folder.resolve("state.json"))).isEqualTo(state.encodePrettily() + "\n");
  }

  @Test
  void writesAnEmptyObject() throws TimeoutException {
    file.write(new JsonObject()).await(TIMEOUT);

    assertThat(file.read().await(TIMEOUT)).isEqualTo(new JsonObject());
  }

  @Test
  void replacesTheObjectOfTheFile() throws TimeoutException {
    file.write(state).await(TIMEOUT);

    file.write(new JsonObject().put("name", "frontend")).await(TIMEOUT);

    assertThat(file.read().await(TIMEOUT)).isEqualTo(new JsonObject().put("name", "frontend"));
  }

  @Test
  void makesTheFoldersOfTheFile() throws TimeoutException {
    JsonFile nested = JsonFile.create(vertx, folder.resolve("data/environments/production.json").toString());

    nested.write(state).await(TIMEOUT);

    assertThat(nested.read().await(TIMEOUT)).isEqualTo(state);
  }

  @Test
  void leavesNoTemporaryFile() throws TimeoutException {
    file.write(state).await(TIMEOUT);

    assertThat(folder).isDirectoryContaining(path -> path.getFileName().toString().equals("state.json"))
        .isDirectoryNotContaining(path -> path.getFileName().toString().equals("state.json.tmp"));
  }

  @Test
  void writesOverATemporaryFileThatAnEarlierWriteLeft() throws TimeoutException, IOException {
    Files.writeString(folder.resolve("state.json.tmp"), "{\"half");

    file.write(state).await(TIMEOUT);

    assertThat(file.read().await(TIMEOUT)).isEqualTo(state);
    assertThat(folder.resolve("state.json.tmp")).doesNotExist();
  }

  @Test
  void readsTheFileAndNotATemporaryFileBesideIt() throws TimeoutException, IOException {
    file.write(state).await(TIMEOUT);
    Files.writeString(folder.resolve("state.json.tmp"), "{\"half");

    assertThat(file.read().await(TIMEOUT)).isEqualTo(state);
  }

  @Test
  void failsOnAFileThatIsNotJson() throws IOException {
    Files.writeString(folder.resolve("state.json"), "{\"half");

    Throwable failure = catchThrowable(() -> file.read().await(TIMEOUT));

    assertThat(failure).isInstanceOf(DecodeException.class);
  }

  @Test
  void failsOnAFileThatHoldsAList() throws IOException {
    Files.writeString(folder.resolve("state.json"), "[1, 2]");

    Throwable failure = catchThrowable(() -> file.read().await(TIMEOUT));

    assertThat(failure).isInstanceOf(DecodeException.class);
  }

  @Test
  void failsToWriteWhereAFileIsInPlaceOfItsFolder() throws IOException {
    Files.writeString(folder.resolve("data"), "a file");
    JsonFile nested = JsonFile.create(vertx, folder.resolve("data/state.json").toString());

    Throwable failure = catchThrowable(() -> nested.write(state).await(TIMEOUT));

    assertThat(failure).isNotNull();
    assertThat(folder.resolve("data")).hasContent("a file");
  }
}
