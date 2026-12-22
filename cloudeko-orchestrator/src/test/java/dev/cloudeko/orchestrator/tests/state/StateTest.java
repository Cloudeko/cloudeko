package dev.cloudeko.orchestrator.tests.state;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.state.PackageState;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.plan.PackageChange;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StateTest {

  private final ResourceAddress address = new ResourceAddress("workloads.state");
  private final State state = new State(0, Map.of(), Map.of()).put(address, new ResourceState("workloads", Map.of(),
      new JsonObject(), new JsonObject()));

  private PackageChange change(String name, String version) {
    return new PackageChange().setName(name)
        .setVersion(version)
        .setUrl("https://releases.example.com/" + name + "/" + version)
        .setDigest("sha256:" + "ab".repeat(32));
  }

  @Test
  void countsEachChangeOfTheState() {
    assertThat(state.serial()).isEqualTo(1);
    assertThat(state.remove(address).serial()).isEqualTo(2);
    assertThat(state.remove(address).resourcesByAddress()).isEmpty();
    assertThat(state.resourcesByAddress()).containsOnlyKeys(address);
  }

  @Test
  void installsAPackageWithoutAPreviousVersion() {
    State installed = state.install(List.of(change("weather", "1.1.0")));

    assertThat(installed.serial()).isEqualTo(2);
    assertThat(installed.packagesByName()).containsOnlyKeys("weather");
    assertThat(installed.packagesByName().get("weather")).isEqualTo(new PackageState("1.1.0",
        "https://releases.example.com/weather/1.1.0", "sha256:" + "ab".repeat(32), null));
    assertThat(state.packagesByName()).isEmpty();
  }

  @Test
  void keepsTheVersionBeforeTheInstalledOneAndNothingBeforeThat() {
    State installed = state.install(List.of(change("weather", "1.0.0")))
        .install(List.of(change("weather", "1.1.0")))
        .install(List.of(change("weather", "1.2.0")));

    PackageState weather = installed.packagesByName().get("weather");
    assertThat(weather.version()).isEqualTo("1.2.0");
    assertThat(weather.previous().version()).isEqualTo("1.1.0");
    assertThat(weather.previous().previous()).isNull();
  }

  @Test
  void installsSeveralPackagesInOneWriteAndKeepsTheResources() {
    State installed = state.install(List.of(change("weather", "1.1.0"), change("frontend", "2.0.0")));

    assertThat(installed.serial()).isEqualTo(2);
    assertThat(installed.packagesByName()).containsOnlyKeys("weather", "frontend");
    assertThat(installed.resourcesByAddress()).containsOnlyKeys(address);
  }

  @Test
  void keepsThePackagesWhenAResourceChanges() {
    State installed = state.install(List.of(change("weather", "1.1.0")));

    assertThat(installed.remove(address).packagesByName()).containsOnlyKeys("weather");
    assertThat(installed.put(address, state.resourcesByAddress().get(address)).packagesByName()).containsOnlyKeys(
        "weather");
  }

  @Test
  void turnsAnInstalledVersionIntoTheChangeThatInstallsItAgain() {
    PackageState previous = new PackageState("1.1.0", "https://releases.example.com/weather/1.1.0", "sha256:"
        + "ab".repeat(32), null);

    PackageChange change = previous.toChange("weather", "1.2.0");

    assertThat(change.toJson()).isEqualTo(new JsonObject()
        .put("name", "weather")
        .put("version", "1.1.0")
        .put("previousVersion", "1.2.0")
        .put("url", "https://releases.example.com/weather/1.1.0")
        .put("digest", "sha256:" + "ab".repeat(32)));
  }
}
