package dev.cloudeko.engine.tests.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.impl.BuildsProvider;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonArray;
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

@ExtendWith(VertxExtension.class)
class BuildsProviderTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  @TempDir
  private Path folder;
  private Path project;
  private Path data;
  private BuildsProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx) throws IOException {
    project = Files.createDirectories(folder.resolve("project"));
    data = folder.resolve("data");
    Files.createDirectories(project.resolve("app/src"));
    Files.writeString(project.resolve("app/src/Main.txt"), "one");
    Files.writeString(project.resolve("app/notes.txt"), "not watched");
    provider = new BuildsProvider(vertx, project.toString(), data.toString());
  }

  private JsonObject keys(String script) {
    return new JsonObject().put("dir", "app").put("command", new JsonArray().add("/bin/sh").add("-c").add(script))
        .put("watch", new JsonArray().add("src/**")).put("output", "out.txt");
  }

  @Test
  void plansTheOutputAndTheDigestOfItsSources() throws TimeoutException {
    PlannedChange change = provider.plan("builds.app", null, keys("cat src/Main.txt > out.txt"), Set.of()).await(
        TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes().getString("output")).isEqualTo(project.resolve("app/out.txt").toString());
    assertThat(change.attributes().getString("sources")).matches("sha256:[0-9a-f]{64}");
    assertThat(change.attributes().containsKey("digest")).isFalse();
  }

  @Test
  void runsTheCommandInItsFolderAndDigestsTheOutput() throws TimeoutException, IOException {
    JsonObject attributes = provider.apply("builds.app", null, keys("cat src/Main.txt > out.txt; echo built"))
        .await(TIMEOUT);

    assertThat(Files.readString(project.resolve("app/out.txt"))).isEqualTo("one");
    assertThat(attributes.getString("digest")).matches("sha256:[0-9a-f]{64}");
    assertThat(Files.readString(data.resolve("builds/app.log"))).isEqualTo("built\n");
  }

  @Test
  void plansNoChangeWhileTheWatchedFilesAreTheSame() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("builds.app", null, keys("cat src/Main.txt > out.txt")).await(TIMEOUT);
    Files.writeString(project.resolve("app/notes.txt"), "changed, but not watched");

    PlannedChange change = provider.plan("builds.app", prior, keys("cat src/Main.txt > out.txt"), Set.of()).await(
        TIMEOUT);

    assertThat(change.action()).isNull();
    assertThat(change.attributes()).isEqualTo(prior);
  }

  @Test
  void plansAnUpdateWhenAWatchedFileChanged() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("builds.app", null, keys("cat src/Main.txt > out.txt")).await(TIMEOUT);
    Files.createDirectories(project.resolve("app/src/deep"));
    Files.writeString(project.resolve("app/src/deep/Other.txt"), "two");

    PlannedChange change = provider.plan("builds.app", prior, keys("cat src/Main.txt > out.txt"), Set.of()).await(
        TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.attributes().getString("sources")).isNotEqualTo(prior.getString("sources"));
    assertThat(change.attributes().containsKey("digest")).isFalse();
  }

  @Test
  void plansAnUpdateWhenTheCommandChanged() throws TimeoutException {
    JsonObject prior = provider.apply("builds.app", null, keys("cat src/Main.txt > out.txt")).await(TIMEOUT);

    PlannedChange change = provider.plan("builds.app", prior, keys("cp src/Main.txt out.txt"), Set.of("command"))
        .await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
  }

  @Test
  void failsWhenTheCommandFailsAndNamesItsLog() throws TimeoutException {
    Throwable failure = catchThrowable(() -> provider.apply("builds.app", null, keys("echo broken; exit 3")).await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("/bin/sh exited with code 3, and its "
        + "output is in " + data.resolve("builds/app.log") + ".");
  }

  @Test
  void failsWhenTheProgramDoesNotExist() {
    JsonObject keys = keys("").put("command", new JsonArray().add("/no/such/program"));

    assertThat(catchThrowable(() -> provider.apply("builds.app", null, keys).await(TIMEOUT))).hasMessageStartingWith(
        "/no/such/program cannot run in " + project.resolve("app") + ": ");
  }

  @Test
  void failsWhenTheCommandWritesNoOutput() {
    assertThat(catchThrowable(() -> provider.apply("builds.app", null, keys("true")).await(TIMEOUT))).hasMessageContaining(
        project.resolve("app/out.txt").toString());
  }

  @Test
  void readsTheBuildWhileItsOutputExists() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("builds.app", null, keys("cat src/Main.txt > out.txt")).await(TIMEOUT);

    assertThat(provider.read("builds.app", prior).await(TIMEOUT)).isEqualTo(prior);
    Files.delete(project.resolve("app/out.txt"));
    assertThat(provider.read("builds.app", prior).await(TIMEOUT)).isNull();
  }
}
