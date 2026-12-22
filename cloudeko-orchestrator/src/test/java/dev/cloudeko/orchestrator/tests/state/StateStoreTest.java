package dev.cloudeko.orchestrator.tests.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.state.PackageState;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.orchestrator.state.StateStoreImpl;
import dev.cloudeko.plan.PackageChange;
import dev.cloudeko.plan.Target;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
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
    store = new StateStoreImpl(vertx, data.toString(), "weather", "1.0.0", target);
  }

  private State state() {
    return new State(0, Map.of(), Map.of()).put(new ResourceAddress("workloads.state"), new ResourceState("workloads",
        Map.of("run", "sha256:00"), new JsonObject().put("run", "always"), new JsonObject().put("pid", 41822).put(
            "data", "/data/state")));
  }

  @Test
  void readsAnEmptyStateWithoutAFile() throws TimeoutException {
    State state = store.read().await(TIMEOUT);

    assertThat(state).isEqualTo(new State(0, Map.of(), Map.of()));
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
              "shown": {"run": "always"},
              "attributes": {"pid": 41822, "data": "/data/state"}
            }
          },
          "packages": {}
        }
        """));
  }

  @Test
  void replacesTheWholeFileAndLeavesNoTemporaryFile() throws TimeoutException, IOException {
    store.write(state()).await(TIMEOUT);

    store.write(state().remove(new ResourceAddress("workloads.state"))).await(TIMEOUT);

    assertThat(store.read().await(TIMEOUT).resourcesByAddress()).isEmpty();
    assertThat(store.read().await(TIMEOUT).serial()).isEqualTo(2);
    try (Stream<Path> files = Files.list(data)) {
      assertThat(files.map(file -> file.getFileName().toString())).containsExactly("state.json");
    }
  }

  @Test
  void readsAStateOfAnotherVersionOfTheApplicationAndWritesItsOwnVersion() throws TimeoutException, IOException {
    new StateStoreImpl(vertx, data.toString(), "weather", "0.9.0", target).write(state()).await(TIMEOUT);

    store.write(store.read().await(TIMEOUT).remove(new ResourceAddress("workloads.state"))).await(TIMEOUT);

    assertThat(new JsonObject(Files.readString(data.resolve("state.json"))).getJsonObject("app").getString(
        "version")).isEqualTo("1.0.0");
  }

  @Test
  void failsOnAStateOfAnotherApplication() throws TimeoutException {
    new StateStoreImpl(vertx, data.toString(), "news", "1.0.0", target).write(state()).await(TIMEOUT);

    assertThat(catchThrowable(() -> store.read().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage(data.resolve("state.json") + " holds news for the target {os=linux, arch=x64, env=dev}, not "
            + "weather for the target {os=linux, arch=x64, env=dev}.");
  }

  @Test
  void failsOnAStateOfAnotherTarget() throws TimeoutException {
    new StateStoreImpl(vertx, data.toString(), "weather", "1.0.0", new Target(target).addLabel("env",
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
  void writesTheInstalledVersionOfEachPackageWithItsPreviousOne() throws TimeoutException, IOException {
    State installed = state().install(List.of(change("1.1.0", "11"))).install(List.of(change("1.2.0", "12")));

    store.write(installed).await(TIMEOUT);

    assertThat(new JsonObject(Files.readString(data.resolve("state.json"))).getJsonObject("packages")).isEqualTo(
        new JsonObject().put("weather", new JsonObject()
            .put("version", "1.2.0")
            .put("url", "https://releases.example.com/weather/1.2.0/weather.jar")
            .put("digest", "sha256:" + "12".repeat(32))
            .put("previous", new JsonObject()
                .put("version", "1.1.0")
                .put("url", "https://releases.example.com/weather/1.1.0/weather.jar")
                .put("digest", "sha256:" + "11".repeat(32))
                .putNull("previous"))));
  }

  @Test
  void readsThePackagesItWrote() throws TimeoutException {
    State installed = state().install(List.of(change("1.1.0", "11"))).install(List.of(change("1.2.0", "12")));
    store.write(installed).await(TIMEOUT);

    State read = store.read().await(TIMEOUT);

    assertThat(read).isEqualTo(installed);
    assertThat(read.packagesByName().get("weather").previous()).isEqualTo(new PackageState("1.1.0",
        "https://releases.example.com/weather/1.1.0/weather.jar", "sha256:" + "11".repeat(32), null));
  }

  @Test
  void readsAStateWithoutPackagesAsOneWithNone() throws TimeoutException, IOException {
    Files.createDirectories(data);
    Files.writeString(data.resolve("state.json"), """
        {"serial": 4, "app": {"name": "weather", "version": "1.0.0"},
         "target": {"os": "linux", "arch": "x64", "env": "dev"}, "resources": {}}
        """);

    State read = store.read().await(TIMEOUT);

    assertThat(read.serial()).isEqualTo(4);
    assertThat(read.packagesByName()).isEmpty();
  }

  @Test
  void failsOnAResourceWhoseAddressIsNotOne() throws IOException {
    Files.createDirectories(data);
    Files.writeString(data.resolve("state.json"), """
        {"serial": 4, "app": {"name": "weather", "version": "1.0.0"},
         "target": {"os": "linux", "arch": "x64", "env": "dev"},
         "resources": {"weather": {"type": "workloads", "keys": {}, "attributes": {}}}}
        """);

    assertThat(catchThrowable(() -> store.read().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage(data.resolve("state.json") + " holds weather is not a resource address. An address is "
            + "<SECTION>.<NAME>.");
  }

  private PackageChange change(String version, String digest) {
    return new PackageChange().setName("weather")
        .setVersion(version)
        .setUrl("https://releases.example.com/weather/" + version + "/weather.jar")
        .setDigest("sha256:" + digest.repeat(32));
  }
}
