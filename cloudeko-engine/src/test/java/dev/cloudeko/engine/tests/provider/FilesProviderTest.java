package dev.cloudeko.engine.tests.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.impl.FilesProvider;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class FilesProviderTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final String DIGEST_OF_HELLO = "sha256:2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";

  @TempDir
  private Path data;
  private FilesProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx) {
    provider = new FilesProvider(vertx.fileSystem(), data.toString());
  }

  private JsonObject keys(String name, String content) {
    return new JsonObject().put("name", name).put("content", content);
  }

  @Test
  void plansTheCreationWithThePathAndTheDigestOfTheContent() throws TimeoutException {
    PlannedChange change = provider.plan("files.routes", null, keys("routes.yaml", "hello"), Set.of("name",
        "content")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes()).isEqualTo(new JsonObject().put("path", data + "/files/routes/routes.yaml").put(
        "digest", DIGEST_OF_HELLO));
  }

  @Test
  void plansAPathWithoutADigestWhenTheContentIsNotKnown() throws TimeoutException {
    PlannedChange change = provider.plan("files.routes", null, new JsonObject().put("name", "routes.yaml"), Set.of(
        "content")).await(TIMEOUT);

    assertThat(change.attributes()).isEqualTo(new JsonObject().put("path", data + "/files/routes/routes.yaml"));
  }

  @Test
  void plansNoPathWhenTheNameIsNotKnown() throws TimeoutException {
    PlannedChange change = provider.plan("files.routes", null, new JsonObject().put("content", "hello"), Set.of(
        "name")).await(TIMEOUT);

    assertThat(change.attributes()).isEqualTo(new JsonObject().put("digest", DIGEST_OF_HELLO));
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "a/b", "/etc/passwd", "a\\b", ".", ".." })
  void refusesANameThatIsNotAFileName(String name) {
    Throwable failure = catchThrowable(() -> provider.plan("files.routes", null, keys(name, "hello"), Set.of())
        .await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("files.routes has the name '" + name
        + "', which is not the name of a file.");
  }

  @Test
  void acceptsANameThatOnlyLooksLikeAPath() throws TimeoutException {
    PlannedChange change = provider.plan("files.routes", null, keys("..routes", "hello"), Set.of()).await(TIMEOUT);

    assertThat(change.attributes().getString("path")).isEqualTo(data + "/files/routes/..routes");
  }

  @Test
  void writesTheContentUnderItsNameInTheFolderOfTheResource() throws TimeoutException, IOException {
    JsonObject attributes = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);

    assertThat(attributes.getString("digest")).isEqualTo(DIGEST_OF_HELLO);
    assertThat(data.resolve("files/routes/routes.yaml")).hasContent("hello");
  }

  @Test
  void plansNoChangeWhenTheKeysAreTheSame() throws TimeoutException {
    JsonObject prior = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);

    PlannedChange change = provider.plan("files.routes", prior, keys("routes.yaml", "hello"), Set.of()).await(
        TIMEOUT);

    assertThat(change.action()).isNull();
    assertThat(change.attributes()).isEqualTo(prior);
  }

  @Test
  void updatesTheFileWhenItsContentChanged() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);

    PlannedChange change = provider.plan("files.routes", prior, keys("routes.yaml", "bye"), Set.of("content"))
        .await(TIMEOUT);
    provider.apply("files.routes", prior, keys("routes.yaml", "bye")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.attributes().getString("digest")).isNotEqualTo(DIGEST_OF_HELLO);
    assertThat(data.resolve("files/routes/routes.yaml")).hasContent("bye");
  }

  @Test
  void replacesTheFileOfTheOldNameWhenItIsRenamed() throws TimeoutException {
    JsonObject prior = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);

    PlannedChange change = provider.plan("files.routes", prior, keys("routes.toml", "hello"), Set.of("name")).await(
        TIMEOUT);
    JsonObject renamed = provider.apply("files.routes", prior, keys("routes.toml", "hello")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.attributes().getString("path")).isEqualTo(data + "/files/routes/routes.toml");
    assertThat(renamed.getString("path")).isEqualTo(data + "/files/routes/routes.toml");
    assertThat(data.resolve("files/routes/routes.toml")).hasContent("hello");
    assertThat(data.resolve("files/routes/routes.yaml")).doesNotExist();
  }

  @Test
  void renamesAFileWhoseOldFileIsGone() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);
    Files.delete(data.resolve("files/routes/routes.yaml"));

    provider.apply("files.routes", prior, keys("routes.toml", "hello")).await(TIMEOUT);

    assertThat(data.resolve("files/routes/routes.toml")).hasContent("hello");
  }

  @Test
  void keepsTheFilesOfTwoResourcesWithTheSameNameApart() throws TimeoutException {
    provider.apply("files.routes", null, keys("config.yaml", "one")).await(TIMEOUT);
    provider.apply("files.settings", null, keys("config.yaml", "two")).await(TIMEOUT);

    assertThat(data.resolve("files/routes/config.yaml")).hasContent("one");
    assertThat(data.resolve("files/settings/config.yaml")).hasContent("two");
  }

  @Test
  void readsTheFileUntilItIsGone() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);

    assertThat(provider.read("files.routes", prior).await(TIMEOUT)).isEqualTo(prior);
    Files.delete(data.resolve("files/routes/routes.yaml"));
    assertThat(provider.read("files.routes", prior).await(TIMEOUT)).isNull();
  }

  @Test
  void deletesTheFileAndAFileThatIsGone() throws TimeoutException {
    JsonObject prior = provider.apply("files.routes", null, keys("routes.yaml", "hello")).await(TIMEOUT);

    provider.delete("files.routes", prior).await(TIMEOUT);
    provider.delete("files.routes", prior).await(TIMEOUT);

    assertThat(data.resolve("files/routes/routes.yaml")).doesNotExist();
  }
}
