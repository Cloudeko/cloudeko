package dev.cloudeko.plan.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlanTest {

  private final ResourceChange change = new ResourceChange().setAction(ChangeAction.UPDATE)
      .setAddress(new ResourceAddress("workloads.weather"))
      .setReasons(List.of("command"))
      .setBefore(new JsonObject().put("pid", 12))
      .setAfter(new JsonObject().put("command", "(known after apply)"))
      .setUnknownKeys(Set.of("command"))
      .setKeyDigests(Map.of("run", "hmac-sha256:ab"));

  @Test
  void keepsEveryPropertyOfAChangeThroughJson() {
    ResourceChange read = new ResourceChange(change.toJson());

    assertThat(read.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(read.getAddress()).isEqualTo(new ResourceAddress("workloads.weather"));
    assertThat(read.getReasons()).containsExactly("command");
    assertThat(read.getBefore()).isEqualTo(new JsonObject().put("pid", 12));
    assertThat(read.getAfter()).isEqualTo(new JsonObject().put("command", "(known after apply)"));
    assertThat(read.getUnknownKeys()).containsExactly("command");
    assertThat(read.getKeyDigests()).containsExactly(Map.entry("run", "hmac-sha256:ab"));
  }

  @Test
  void keepsAChangeWithoutBeforeOrUnknownKeys() {
    ResourceChange created = new ResourceChange().setAction(ChangeAction.CREATE).setAddress(new ResourceAddress(
        "workloads.proxy")).setReasons(List.of()).setAfter(new JsonObject());

    ResourceChange read = new ResourceChange(created.toJson());

    assertThat(read.getBefore()).isNull();
    assertThat(read.getUnknownKeys()).isEmpty();
    assertThat(read.getKeyDigests()).isEmpty();
  }

  @Test
  void keepsARestartWithTheAddressesItDependsOnThroughJson() {
    ResourceChange restart = new ResourceChange().setAction(ChangeAction.RESTART).setAddress(new ResourceAddress(
        "workloads.frontend")).setReasons(List.of("workloads.weather"));

    ResourceChange read = new ResourceChange(restart.toJson());

    assertThat(read.getAction()).isEqualTo(ChangeAction.RESTART);
    assertThat(read.getReasons()).containsExactly("workloads.weather");
  }

  @Test
  void keepsItsSerialEnvironmentTargetAndChangesInOrderThroughJson() {
    Target target = new Target().addLabel("os", "linux").addLabel("env", "dev");
    ResourceChange other = new ResourceChange().setAction(ChangeAction.DELETE).setAddress(new ResourceAddress(
        "artifacts.old"));
    Plan plan = new Plan().setSerial(7).setEnvironment("dev").setTarget(target).setChanges(List.of(change, other));

    Plan read = new Plan(plan.toJson());

    assertThat(read.getSerial()).isEqualTo(7);
    assertThat(read.getEnvironment()).isEqualTo("dev");
    assertThat(read.getTarget()).isEqualTo(target);
    assertThat(read.getChanges()).extracting(ResourceChange::getAddress).containsExactly(change.getAddress(), other
        .getAddress());
    assertThat(read.isEmpty()).isFalse();
    assertThat(plan.toJson().containsKey("empty")).isFalse();
  }

  @Test
  void isEmptyWithoutChanges() {
    assertThat(new Plan().isEmpty()).isTrue();
    assertThat(new Plan(new Plan().setEnvironment("dev").toJson()).isEmpty()).isTrue();
  }

  @Test
  void keepsWhatAnApplyDidThroughJson() {
    ApplyResult result = new ApplyResult(new ApplyResult().setChanges(List.of(change)).setSerial(9).toJson());

    assertThat(result.getSerial()).isEqualTo(9);
    assertThat(result.getChanges()).singleElement().extracting(ResourceChange::getAddress).isEqualTo(change
        .getAddress());
    assertThat(new ApplyResult().getChanges()).isEmpty();
  }

  @Test
  void comparesTargetsByTheirLabels() {
    Target target = new Target().addLabel("os", "linux");

    assertThat(target).isEqualTo(new Target().setLabels(Map.of("os", "linux"))).hasSameHashCodeAs(new Target(target));
    assertThat(target).isNotEqualTo(new Target().addLabel("os", "windows")).hasToString("{os=linux}");
    assertThat(new Target(target.toJson())).isEqualTo(target);
  }

  @Test
  void namesATargetByItsLabelValuesInTheirOrder() {
    Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64");

    assertThat(target.getName()).isEqualTo("linux-x64");
    assertThat(new Target().addLabel("arch", "x64").addLabel("os", "linux").getName()).isEqualTo("x64-linux");
  }

  @Test
  void namesATargetWithoutLabelsEmpty() {
    assertThat(new Target().getName()).isEmpty();
  }

  @Test
  void keepsTheNameOfATargetOutOfItsJson() {
    Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64");

    assertThat(target.toJson()).isEqualTo(new JsonObject().put("labels", new JsonObject().put("os", "linux").put(
        "arch", "x64")));
    assertThat(new Target(target.toJson())).isEqualTo(target);
  }
}
