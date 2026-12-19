package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.ApplyResult;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.plan.internal.ApplyException;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class ApplyTest extends EngineTest {

  private static final List<List<String>> DEPENDENCIES = List.of(List.of("artifacts.cloudeko-state",
      "workloads.state"), List.of("artifacts.java", "workloads.weather"),
      List.of("workloads.state",
          "workloads.weather"),
      List.of("workloads.weather", "workloads.frontend"), List.of("workloads.frontend",
          "files.routes"),
      List.of("files.routes", "workloads.proxy"), List.of("artifacts.node", "builds.frontend-modules"),
      List.of("builds.frontend-modules", "artifacts.frontend"), List.of("artifacts.frontend", "workloads.frontend"));

  @Test
  void appliesEveryResourceAfterWhatItRefersTo() throws TimeoutException {
    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(calls).hasSize(13).allMatch(call -> call.startsWith("apply "));
    assertThat(DEPENDENCIES).allSatisfy(pair -> assertThat(calls.indexOf("apply " + pair.get(0))).isLessThan(calls
        .indexOf("apply " + pair.get(1))));
  }

  @Test
  void appliesResourcesThatDoNotDependOnEachOtherAtTheSameTime() throws TimeoutException {
    Promise<Void> gate = Promise.promise();
    providers.get("artifacts").hold(gate);
    Future<ApplyResult> applied = environment("dev").plan().update().await(TIMEOUT).apply();

    while (providers.get("artifacts").getStarted() < 4) {
      vertx.timer(10).await(TIMEOUT);
    }

    assertThat(applied.isComplete()).isFalse();
    assertThat(calls).doesNotContain("apply workloads.state", "apply workloads.weather",
        "apply builds.frontend-modules", "apply artifacts.frontend");
    gate.complete();
    assertThat(applied.await(TIMEOUT).getChanges()).hasSize(13);
  }

  @Test
  void givesEachProviderTheKeysEvaluatedWithTheAttributesOfTheApply() throws TimeoutException, IOException {
    append("cloudeko.yaml", "\n  watcher:\n    run: once\n    command: [watch, \"pid-${workloads.state.pid}\"]\n");

    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    long pid = state().getJsonObject("resources").getJsonObject("workloads.state").getJsonObject("attributes")
        .getLong("pid");
    assertThat(providers.get("workloads").getKeys("workloads.watcher").getJsonArray("command").getString(1))
        .isEqualTo("pid-" + pid);
    assertThat(providers.get("workloads").getKeys("workloads.state").getJsonArray("command").getString(1)).isEqualTo(
        "/data/state");
  }

  @Test
  void givesASensitiveValueToItsProviderAndNeverStoresIt() throws TimeoutException, IOException {
    environment("production").plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(providers.get("workloads").getKeys("workloads.weather").getJsonObject("env").getString(
        "FAVOURITES_PASSWORD")).isEqualTo("hunter2");
    assertThat(state().getJsonObject("resources").getJsonObject("secrets.favourites-password").getJsonObject(
        "attributes")).isEqualTo(new JsonObject());
    assertThat(Files.readString(project.resolve(".cloudeko/state.json"))).doesNotContain("hunter2");
  }

  @Test
  void writesTheStateAfterEachResource() throws TimeoutException, IOException {
    ApplyResult result = environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    JsonObject state = state();
    assertThat(result.getSerial()).isEqualTo(13);
    assertThat(state.getLong("serial")).isEqualTo(13);
    assertThat(state.getJsonObject("app")).isEqualTo(new JsonObject().put("name", "weather").put("version",
        "1.0.0"));
    assertThat(state.getJsonObject("target").getString("env")).isEqualTo("dev");
    JsonObject weather = state.getJsonObject("resources").getJsonObject("workloads.weather");
    assertThat(weather.getString("type")).isEqualTo("workloads");
    assertThat(weather.getJsonObject("keys").fieldNames()).containsExactlyInAnyOrder("run", "wait_for", "command", "env",
        "ports", "ready");
    assertThat(weather.getJsonObject("keys").getString("command")).matches("hmac-sha256:[0-9a-f]{64}");
    assertThat(weather.getJsonObject("attributes").getString("data")).isEqualTo("/data/weather");
    assertThat(Files.exists(project.resolve(".cloudeko/state.json.tmp"))).isFalse();
  }

  @Test
  void returnsTheChangesItApplied() throws TimeoutException {
    Plan plan = environment("dev").plan().update().await(TIMEOUT);

    ApplyResult result = plan.apply().await(TIMEOUT);

    assertThat(result.getChanges()).extracting(Change::toJson).isEqualTo(plan.getChanges().stream().map(
        Change::toJson).toList());
  }

  @Test
  void writesNothingForAPlanWithoutChanges() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    calls.clear();

    ApplyResult result = dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(result.getSerial()).isEqualTo(13);
    assertThat(result.getChanges()).isEmpty();
    assertThat(calls).isEmpty();
  }

  @Test
  void stopsAWorkloadBeforeItStartsItsReplacement() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    JsonObject before = state().getJsonObject("resources").getJsonObject("workloads.weather").getJsonObject(
        "attributes");
    calls.clear();
    edit("dev.vars.yaml", "memory: 256m", "memory: 1g");

    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(calls).containsExactly("delete workloads.weather", "apply workloads.weather");
    assertThat(providers.get("workloads").getPrior("workloads.weather")).isEqualTo(before);
  }

  @Test
  void failsWhenTheStateChangedSinceThePlan() throws TimeoutException {
    Environment dev = environment("dev");
    Plan first = dev.plan().update().await(TIMEOUT);
    Plan second = dev.plan().update().await(TIMEOUT);
    first.apply().await(TIMEOUT);

    assertThat(catchThrowable(() -> second.apply().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("The state changed since the plan: its serial is 13, and the plan was made at 0.");
  }

  @Test
  void failsASecondApplyWhileTheFirstHoldsTheLock() throws TimeoutException {
    Promise<Void> gate = Promise.promise();
    providers.get("artifacts").hold(gate);
    Environment dev = environment("dev");
    Plan first = dev.plan().update().await(TIMEOUT);
    Plan second = dev.plan().update().await(TIMEOUT);
    Future<ApplyResult> applying = first.apply();
    while (providers.get("artifacts").getStarted() < 1) {
      vertx.timer(10).await(TIMEOUT);
    }

    assertThat(catchThrowable(() -> second.apply().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("Another apply holds the lock " + project.resolve(".cloudeko/state.lock") + ".");
    gate.complete();
    applying.await(TIMEOUT);
  }

  @Test
  void releasesTheLockAfterAFailedApply() throws TimeoutException {
    providers.get("workloads").fail("workloads.weather");
    Environment dev = environment("dev");
    catchThrowable(() -> dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT));
    providers.put("workloads", new FakeProvider("workloads", calls));
    Environment again = environment("dev");

    ApplyResult result = again.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(result.getChanges()).isNotEmpty();
  }

  @Test
  void stopsAtAFailedResourceAndKeepsWhatWasApplied() throws TimeoutException, IOException {
    providers.get("workloads").fail("workloads.weather");
    Plan plan = environment("dev").plan().update().await(TIMEOUT);

    Throwable failure = catchThrowable(() -> plan.apply().await(TIMEOUT));

    assertThat(failure).isInstanceOf(ApplyException.class).hasMessage(
        "workloads.weather failed: the fake fails to apply workloads.weather");
    assertThat(((ApplyException) failure).getAddress()).isEqualTo("workloads.weather");
    assertThat(calls).doesNotContain("apply workloads.frontend", "apply files.routes", "apply workloads.proxy");
    assertThat(state().getJsonObject("resources").fieldNames()).contains("workloads.state", "artifacts.java")
        .doesNotContain("workloads.weather", "workloads.frontend");
  }

  @Test
  void failsOnAKeyThatIsStillUnknownAtItsApply() throws TimeoutException, IOException {
    int line = append("cloudeko.yaml", "\n  watcher:\n    run: once\n    command: [watch, \"exit-${workloads.state"
        + ".exit}\"]\n");

    Plan plan = environment("dev").plan().update().await(TIMEOUT);

    assertThat(catchThrowable(() -> plan.apply().await(TIMEOUT))).isInstanceOf(ApplyException.class).hasMessage(
        "workloads.watcher failed: " + project.resolve("cloudeko.yaml") + ":" + (line + 2) + ":5: workloads.watcher "
            + "reads attributes that are still unknown in command.");
  }
}
