package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.config.internal.ConfigException;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class PlanTest extends EngineTest {

  private static final List<List<String>> DEPENDENCIES = List.of(List.of("artifacts.cloudeko-state",
      "workloads.state"), List.of("artifacts.java", "workloads.weather"),
      List.of("builds.weather-jar",
          "workloads.weather"),
      List.of("workloads.state", "workloads.weather"), List.of("artifacts.frontend",
          "workloads.frontend"),
      List.of("artifacts.node", "workloads.frontend"), List.of("artifacts.node", "builds.frontend-modules"),
      List.of("builds.frontend-modules", "artifacts.frontend"), List.of("workloads.weather",
          "workloads.frontend"),
      List.of("workloads.frontend", "files.routes"), List.of("artifacts.traefik",
          "workloads.proxy"),
      List.of("files.routes", "workloads.proxy"));

  @Test
  void createsEveryResourceOfTheTargetAtFirst() throws TimeoutException {
    Plan plan = environment("dev").plan().update().await(TIMEOUT);

    assertThat(plan.isEmpty()).isFalse();
    assertThat(addresses(plan.getChanges())).containsExactlyInAnyOrder("artifacts.java", "artifacts.node",
        "artifacts.traefik", "artifacts.cloudeko-state", "artifacts.frontend", "builds.weather-jar", "builds.frontend-modules",
        "files.routes",
        "workloads.state", "workloads.migrate-weather", "workloads.weather", "workloads.frontend", "workloads.proxy");
    assertThat(plan.getChanges()).allSatisfy(change -> {
      assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
      assertThat(change.getReasons()).isEmpty();
      assertThat(change.getBefore()).isNull();
    });
  }

  @Test
  void ordersEveryResourceAfterWhatItRefersTo() throws TimeoutException {
    List<String> order = addresses(environment("dev").plan().update().await(TIMEOUT).getChanges());

    assertThat(DEPENDENCIES).allSatisfy(pair -> assertThat(order.indexOf(pair.get(0))).isLessThan(order.indexOf(pair
        .get(1))));
  }

  @Test
  void showsTheEvaluatedKeysOfEachChange() throws TimeoutException {
    List<Change> changes = environment("dev").plan().update().await(TIMEOUT).getChanges();

    JsonObject weather = change(changes, "workloads.weather").getAfter();
    assertThat(weather.getJsonArray("command")).isEqualTo(new JsonArray().add("/artifacts/java/bin/java").add(
        "-Xmx256m").add("-jar").add("/builds/weather-jar.jar"));
    assertThat(weather.getJsonObject("env").getString("STATE_SOCKET")).isEqualTo("/data/state/state.sock");
    assertThat(weather.getJsonObject("env").getString("FAVOURITES_URL")).isEqualTo("sqlite:favourites.db");
    assertThat(change(changes, "artifacts.java").getAfter().getInteger("strip")).isEqualTo(1);
    assertThat(change(changes, "workloads.frontend").getAfter().getJsonObject("env").getString("WEATHER_URL"))
        .startsWith("http://127.0.0.1:");
  }

  @Test
  void masksASensitiveValueInThePlan() throws TimeoutException {
    List<Change> changes = environment("production").plan().update().await(TIMEOUT).getChanges();

    JsonObject env = change(changes, "workloads.weather").getAfter().getJsonObject("env");
    assertThat(env.getString("FAVOURITES_PASSWORD")).isEqualTo("(sensitive)");
    assertThat(env.getString("FAVOURITES_URL")).isEqualTo("postgresql://db.internal:5432/weather");
    assertThat(changes.toString()).doesNotContain("hunter2");
  }

  @Test
  void findsNoChangeAfterAnApply() throws TimeoutException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    Plan plan = dev.plan().update().await(TIMEOUT);

    assertThat(plan.isEmpty()).isTrue();
    assertThat(plan.getChanges()).isEmpty();
  }

  @Test
  void findsNoChangeAfterAnApplyOfAPlanWithSensitiveValues() throws TimeoutException {
    Environment production = environment("production");
    production.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(production.plan().update().await(TIMEOUT).isEmpty()).isTrue();
  }

  @Test
  void replacesAWorkloadWhoseKeyChangedAndNothingThatDoesNotReadIt() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    edit("dev.vars.yaml", "memory: 256m", "memory: 1g");

    List<Change> changes = dev.plan().update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.weather");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(changes.getFirst().getReasons()).containsExactly("command");
    assertThat(changes.getFirst().getBefore().getString("data")).isEqualTo("/data/weather");
    assertThat(changes.getFirst().getAfter().getJsonArray("command").getString(1)).isEqualTo("-Xmx1g");
  }

  @Test
  void updatesAResourceWhoseProviderDoesNotReplaceIt() throws TimeoutException, IOException {
    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    edit("cloudeko.yaml", "routers:", "routers: {}\n        unused:");

    List<Change> changes = environment("dev").plan().update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("files.routes");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(changes.getFirst().getReasons()).containsExactly("content");
  }

  @Test
  void namesAKeyThatIsGoneAsAReason() throws TimeoutException, IOException {
    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    edit("cloudeko.yaml", "    strip: 1\n    url:\n      select:\n        - when: {os: linux, arch: x64}\n"
        + "          value: https://github.com/adoptium",
        "    url:\n      select:\n"
            + "        - when: {os: linux, arch: x64}\n          value: https://github.com/adoptium");

    List<Change> changes = environment("dev").plan().update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("artifacts.java");
    assertThat(changes.getFirst().getReasons()).containsExactly("strip");
  }

  @Test
  void replacesAResourceThatItIsAskedToReplace() throws TimeoutException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    List<Change> changes = dev.plan().replace("workloads.weather").update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.weather");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(changes.getFirst().getReasons()).isEmpty();
  }

  @Test
  void createsAResourceItIsAskedToReplaceWhenItDoesNotExist() throws TimeoutException {
    List<Change> changes = environment("dev").plan().replace("workloads.weather").update().await(TIMEOUT)
        .getChanges();

    assertThat(change(changes, "workloads.weather").getAction()).isEqualTo(ChangeAction.CREATE);
  }

  @Test
  void plansOnlyAResourceAndWhatDependsOnIt() throws TimeoutException {
    List<Change> changes = environment("dev").plan().only("workloads.frontend").update().await(TIMEOUT)
        .getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.frontend", "files.routes", "workloads.proxy");
    assertThat(change(changes, "workloads.frontend").getAfter().getValue("env")).isEqualTo("(known after apply)");
  }

  @Test
  void plansOnlySeveralResources() throws TimeoutException {
    List<Change> changes = environment("dev").plan().only("artifacts.node").only("artifacts.traefik").update().await(
        TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("artifacts.node", "artifacts.traefik",
        "builds.frontend-modules", "artifacts.frontend", "workloads.frontend", "files.routes", "workloads.proxy");
  }

  @Test
  void failsOnOnlyOrReplaceOfAResourceThatDoesNotExist() throws TimeoutException {
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().only("workloads.wether").update().await(TIMEOUT))).isInstanceOf(
        IllegalArgumentException.class).hasMessage(
            "workloads.wether is neither a resource of the target " + dev
                .getTarget() + " nor in the state.");
    assertThat(catchThrowable(() -> dev.plan().replace("files.route").update().await(TIMEOUT))).hasMessageStartingWith(
        "files.route is neither");
  }

  @Test
  void showsAKeyThatReadsAnAttributeKnownOnlyAfterTheApply() throws TimeoutException, IOException {
    append("cloudeko.yaml", "\n  watcher:\n    run: once\n    command: [watch, \"pid-${workloads.state.pid}\"]\n");

    Change watcher = change(environment("dev").plan().update().await(TIMEOUT).getChanges(), "workloads.watcher");

    assertThat(watcher.getAfter().getValue("command")).isEqualTo("(known after apply)");
    assertThat(watcher.getAfter().getString("run")).isEqualTo("once");
  }

  @Test
  void failsOnACycleNamingEachResourceAndItsLine() throws TimeoutException, IOException {
    int line = append("cloudeko.yaml", "  first:\n    run: once\n    command: [\"${workloads.second.url}\"]\n"
        + "  second:\n    run: once\n    command: [\"${workloads.first.url}\"]\n");
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).isInstanceOf(ConfigException.class)
        .hasMessage(project.resolve("cloudeko.yaml") + ":" + (line + 2) + ":15: a cycle: workloads.first refers to "
            + "workloads.second at line " + (line + 2) + ", workloads.second refers to workloads.first at line "
            + (line + 5) + ".");
  }

  @Test
  void failsOnACycleThroughWaitFor() throws TimeoutException, IOException {
    int line = append("cloudeko.yaml", "  first:\n    run: once\n    command: [\"${workloads.second.url}\"]\n"
        + "  second:\n    run: once\n    command: [run]\n    wait_for: [workloads.first]\n");
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).hasMessageEndingWith(
        "a cycle: workloads.first refers to workloads.second at line " + (line + 2) + ", workloads.second refers to "
            + "workloads.first at line " + (line + 6) + ".");
  }

  @Test
  void failsOnAResourceThatRefersToItself() throws TimeoutException, IOException {
    int line = append("cloudeko.yaml", "  loop:\n    run: once\n    command: [\"${workloads.loop.url}\"]\n");
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).hasMessageEndingWith(":" + (line + 2)
        + ":15: a cycle: workloads.loop refers to workloads.loop at line " + (line + 2) + ".");
  }

  @Test
  void ordersAWorkloadAfterWhatItWaitsFor() throws TimeoutException, IOException {
    append("cloudeko.yaml", "  migrate:\n    run: once\n    command: [migrate]\n    wait_for: [workloads.proxy]\n");

    List<String> order = addresses(environment("dev").plan().update().await(TIMEOUT).getChanges());

    assertThat(order.indexOf("workloads.proxy")).isLessThan(order.indexOf("workloads.migrate"));
  }

  @Test
  void failsOnWaitForOfAResourceThatDoesNotExist() throws TimeoutException, IOException {
    int line = append("cloudeko.yaml", "  migrate:\n    run: once\n    command: [migrate]\n"
        + "    wait_for: [workloads.prox]\n");
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).isInstanceOf(ConfigException.class)
        .hasMessageEndingWith(":" + (line + 3) + ":16: workloads.migrate.wait_for names workloads.prox, which does "
            + "not exist for the target " + dev.getTarget() + ".");
  }

  @Test
  void deletesAResourceThatTheConfigNoLongerHas() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    compatible_with: {env: [production]}\n"
        + "    run: always\n");

    List<Change> changes = environment("dev").plan().update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("workloads.proxy");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.DELETE);
    assertThat(changes.getFirst().getAfter()).isNull();
    assertThat(changes.getFirst().getBefore().getLong("pid")).isNotNull();
  }

  @Test
  void createsAResourceAgainWhenItsProviderNoLongerHasIt() throws TimeoutException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    providers.get("files").forget("files.routes");

    List<Change> changes = dev.plan().update().await(TIMEOUT).getChanges();

    assertThat(addresses(changes)).containsExactly("files.routes");
    assertThat(changes.getFirst().getAction()).isEqualTo(ChangeAction.CREATE);
  }

  @Test
  void failsOnTheStateOfAnotherEnvironment() throws TimeoutException {
    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    Environment production = environment("production");

    assertThat(catchThrowable(() -> production.plan().update().await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage(
            project.resolve(".cloudeko/state.json") + " holds weather for the "
                + "target " + machine().replace("}", ", env=dev}") + ", not weather for the target " + production
                    .getTarget()
                + ".");
  }

  @Test
  void failsOnAMachineWhoseTargetIsNotInTargets() throws TimeoutException, IOException {
    String other = machine().equals("{os=windows, arch=x64}") ? "{os: linux, arch: x64}" : "{os: windows, arch: x64}";
    edit("cloudeko.yaml", "targets:\n  - {os: linux,   arch: x64}\n  - {os: linux,   arch: arm64}\n"
        + "  - {os: windows, arch: x64}\n", "targets:\n  - " + other + "\n");
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).isInstanceOf(IllegalStateException.class)
        .hasMessage("targets of cloudeko.yaml has no target " + machine() + ", the target of this machine.");
  }

  @Test
  void failsOnAValuesFileThatChangedAfterTheDeployment() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    append("dev.vars.yaml", "colour: red\n");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).isInstanceOf(ConfigException.class)
        .hasMessageEndingWith("dev.vars.yaml:2:9: the variable colour is not declared in variables.");
  }
}
