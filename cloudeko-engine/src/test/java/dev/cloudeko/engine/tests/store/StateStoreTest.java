package dev.cloudeko.engine.tests.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.store.impl.StateStoreImpl;
import dev.cloudeko.engine.store.internal.ResourceState;
import dev.cloudeko.engine.store.internal.State;
import dev.cloudeko.engine.store.internal.StateStore;
import io.vertx.core.Vertx;
import io.vertx.core.file.AsyncFile;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class StateStoreTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  @TempDir
  private Path folder;
  private Path data;
  private Vertx vertx;
  private final Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev");
  private StateStore store;

  @BeforeEach
  void createStore(Vertx vertx) {
    this.vertx = vertx;
    data = folder.resolve("data");
    store = new StateStoreImpl(vertx.fileSystem(), data.toString(), "weather", "1.0.0", target);
  }

  private State state() {
    return new State(0, Map.of()).put("workloads.state", new ResourceState("workloads", Map
        .of("run", "sha256:00"),
        new JsonObject().put("pid", 41822).put("ports", new JsonObject().put("http",
            40113))));
  }

  @Test
  void readsAnEmptyStateWithoutAFile() throws TimeoutException {
    State state = store.read().await(TIMEOUT);

    assertThat(state).isEqualTo(new State(0, Map.of()));
  }

  @Test
  void readsTheStateItWrote() throws TimeoutException {
    store.write(state()).await(TIMEOUT);

    assertThat(store.read().await(TIMEOUT)).isEqualTo(state());
  }

  @Test
  void writesTheStateAsJson() throws TimeoutException, IOException {
    store.write(state()).await(TIMEOUT);

    assertThat(new JsonObject(Files.readString(data.resolve("state.json")))).isEqualTo(new JsonObject("""
        {
          "serial": 1,
          "app": {"name": "weather", "version": "1.0.0"},
          "target": {"os": "linux", "arch": "x64", "env": "dev"},
          "resources": {
            "workloads.state": {
              "type": "workloads",
              "keys": {"run": "sha256:00"},
              "attributes": {"pid": 41822, "ports": {"http": 40113}}
            }
          }
        }
        """));
  }

  @Test
  void replacesTheWholeFileAndLeavesNoTemporaryFile() throws TimeoutException, IOException {
    store.write(state()).await(TIMEOUT);

    store.write(state().remove("workloads.state")).await(TIMEOUT);

    assertThat(store.read().await(TIMEOUT).resourcesByAddress()).isEmpty();
    assertThat(store.read().await(TIMEOUT).serial()).isEqualTo(2);
    try (var files = Files.list(data)) {
      assertThat(files.map(file -> file.getFileName().toString())).containsExactly("state.json");
    }
  }

  @Test
  void readsAStateOfAnotherVersionOfTheApplicationAndWritesItsOwnVersion() throws TimeoutException, IOException {
    new StateStoreImpl(vertx.fileSystem(), data.toString(), "weather", "0.9.0", target).write(state()).await(TIMEOUT);

    store.write(store.read().await(TIMEOUT).remove("workloads.state")).await(TIMEOUT);

    assertThat(new JsonObject(Files.readString(data.resolve("state.json"))).getJsonObject("app").getString(
        "version")).isEqualTo("1.0.0");
  }

  @Test
  void failsOnAStateOfAnotherApplication() throws TimeoutException {
    new StateStoreImpl(vertx.fileSystem(), data.toString(), "news", "1.0.0", target).write(state()).await(TIMEOUT);

    assertThat(catchThrowable(() -> store.read().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage(data.resolve("state.json") + " holds news for the target {os=linux, arch=x64, env=dev}, not "
            + "weather for the target {os=linux, arch=x64, env=dev}.");
  }

  @Test
  void failsOnAStateOfAnotherTarget() throws TimeoutException {
    new StateStoreImpl(vertx.fileSystem(), data.toString(), "weather", "1.0.0", new Target(target).addLabel("env",
        "production")).write(state()).await(TIMEOUT);

    assertThat(catchThrowable(() -> store.read().await(TIMEOUT))).hasMessage(data.resolve("state.json")
        + " holds weather for the target {os=linux, arch=x64, env=production}, not weather for the target "
        + "{os=linux, arch=x64, env=dev}.");
  }

  @Test
  void failsOnAFileThatIsNotJson() throws IOException {
    Files.createDirectories(data);
    Files.writeString(data.resolve("state.json"), "{serial: ");

    assertThat(catchThrowable(() -> store.read().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith(data.resolve("state.json") + " is not JSON: ");
  }

  @Test
  void createsTheDataFolderToLock() throws TimeoutException {
    store.lock().await(TIMEOUT).close().await(TIMEOUT);

    assertThat(Files.isRegularFile(data.resolve("state.lock"))).isTrue();
  }

  @Test
  void failsToLockWhileTheLockIsHeld() throws TimeoutException {
    AsyncFile lock = store.lock().await(TIMEOUT);

    assertThat(catchThrowable(() -> store.lock().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("Another apply holds the lock " + data.resolve("state.lock") + ".");
    lock.close().await(TIMEOUT);
  }

  @Test
  void locksAgainOnceTheLockIsClosed() throws TimeoutException {
    store.lock().await(TIMEOUT).close().await(TIMEOUT);

    AsyncFile lock = store.lock().await(TIMEOUT);

    assertThat(lock).isNotNull();
    lock.close().await(TIMEOUT);
  }

  @Test
  void countsEachChangeOfTheState() {
    State state = state();

    assertThat(state.serial()).isEqualTo(1);
    assertThat(state.remove("workloads.state").serial()).isEqualTo(2);
    assertThat(state.remove("workloads.state").resourcesByAddress()).isEmpty();
    assertThat(state.resourcesByAddress()).containsOnlyKeys("workloads.state");
  }
}
