package dev.cloudeko.engine.tests.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.Environment;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class DestroyTest extends EngineTest {

  private static final List<List<String>> DEPENDENTS = List.of(List.of("workloads.proxy", "files.routes"), List.of(
      "files.routes", "workloads.frontend"), List.of("workloads.frontend", "workloads.weather"),
      List.of(
          "workloads.weather", "workloads.state"),
      List.of("workloads.state", "artifacts.cloudeko-state"));

  @Test
  void deletesEveryResourceWhatDependsOnItFirst() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    calls.clear();

    List<Change> changes = dev.plan().destroy().await(TIMEOUT).getChanges();
    dev.plan().destroy().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(changes).hasSize(13).allSatisfy(change -> {
      assertThat(change.getAction()).isEqualTo(ChangeAction.DELETE);
      assertThat(change.getAfter()).isNull();
      assertThat(change.getBefore()).isNotNull();
    });
    assertThat(DEPENDENTS).allSatisfy(pair -> {
      assertThat(addresses(changes).indexOf(pair.get(0))).isLessThan(addresses(changes).indexOf(pair.get(1)));
      assertThat(calls.indexOf("delete " + pair.get(0))).isLessThan(calls.indexOf("delete " + pair.get(1)));
    });
    assertThat(state().getJsonObject("resources").isEmpty()).isTrue();
    assertThat(state().getLong("serial")).isEqualTo(26);
  }

  @Test
  void masksASensitiveAttributeOfADeletion() throws TimeoutException {
    Environment production = environment("production");
    production.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    List<Change> changes = production.plan().destroy().await(TIMEOUT).getChanges();

    assertThat(change(changes, "secrets.favourites-password").getBefore().isEmpty()).isTrue();
    assertThat(changes.toString()).doesNotContain("hunter2");
  }

  @Test
  void createsEverythingAgainAfterADestroy() throws TimeoutException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    dev.plan().destroy().await(TIMEOUT).apply().await(TIMEOUT);

    List<Change> changes = dev.plan().update().await(TIMEOUT).getChanges();

    assertThat(changes).hasSize(13).allMatch(change -> change.getAction() == ChangeAction.CREATE);
  }

  @Test
  void plansNothingForAnEmptyState() throws TimeoutException {
    assertThat(environment("dev").plan().destroy().await(TIMEOUT).isEmpty()).isTrue();
  }

  @Test
  void deletesOnlyAResourceAndWhatDependsOnIt() throws TimeoutException, IOException {
    Environment dev = environment("dev");
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    List<Change> changes = dev.plan().only("workloads.weather").destroy().await(TIMEOUT).getChanges();
    dev.plan().only("workloads.weather").destroy().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(addresses(changes)).containsExactly("workloads.proxy", "files.routes", "workloads.frontend",
        "workloads.weather");
    assertThat(state().getJsonObject("resources").fieldNames()).hasSize(9).contains("workloads.state",
        "artifacts.java");
  }

  @Test
  void deletesAResourceThatTheConfigNoLongerHasFirst() throws TimeoutException, IOException {
    environment("dev").plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    edit("cloudeko.yaml", "  proxy:\n    run: always\n", "  proxy:\n    compatible_with: {env: [production]}\n"
        + "    run: always\n");

    List<String> order = addresses(environment("dev").plan().destroy().await(TIMEOUT).getChanges());

    assertThat(order).hasSize(13);
    assertThat(order.getFirst()).isEqualTo("workloads.proxy");
  }

  @Test
  void failsOnReplace() throws TimeoutException {
    Environment dev = environment("dev");

    assertThat(catchThrowable(() -> dev.plan().replace("workloads.weather").destroy().await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("A destroy replaces nothing, and replace names workloads.weather.");
  }
}
