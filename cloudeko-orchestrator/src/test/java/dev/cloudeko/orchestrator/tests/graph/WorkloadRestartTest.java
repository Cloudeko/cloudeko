package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.graph.ApplyableResource;
import dev.cloudeko.orchestrator.graph.PlannableResource;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorkloadRestartTest {

  private final List<String> calls = new ArrayList<>();
  private final FakeEvaluationContext context = new FakeEvaluationContext().section(new FakeProvider(
      new WorkloadType(), calls));
  private final Workload web = new Workload("web");
  private final ResourceAddress address = new ResourceAddress("workloads.web");
  private final JsonObject prior = new JsonObject().put("data", "/data/web").put("pid", 7);

  private KeyEvaluation keys(String run) {
    return new KeyEvaluation(new JsonObject().put("run", run), new JsonObject().put("run", run), Set.of(), Map.of(
        "run", "sha256:" + run), Map.of());
  }

  private FakeEvaluationContext exists(String run) {
    return context.evaluation("workloads.web", keys(run)).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", keys(run).digests(), keys(run).shown(), prior));
  }

  private ResourceChange change(String changed, ChangeAction action) {
    return new ResourceChange().setAddress(new ResourceAddress(changed)).setAction(action).setReasons(List.of())
        .setUnknownKeys(Set.of()).setKeyDigests(Map.of());
  }

  private ResourceChange plan() {
    new PlannableResource(web, false).execute(context).await();
    return context.getChange(address);
  }

  private ResourceChange restart() {
    return new ResourceChange().setAddress(address).setAction(ChangeAction.RESTART).setReasons(List.of(
        "workloads.api")).setBefore(keys("always").shown()).setUnknownKeys(Set.of()).setKeyDigests(keys("always").digests());
  }

  @Test
  void restartsAnAlwaysWhenAWorkloadItDependsOnIsReplaced() {
    exists("always").dependency("workloads.web", "workloads.api").change(change("workloads.api",
        ChangeAction.REPLACE));

    ResourceChange change = plan();

    assertThat(change.getAction()).isEqualTo(ChangeAction.RESTART);
    assertThat(change.getReasons()).containsExactly("workloads.api");
    assertThat(change.getBefore()).isEqualTo(keys("always").shown());
    assertThat(context.getAttributes(address)).isEqualTo(prior);
  }

  @Test
  void restartsAnAlwaysWhenAWorkloadItDependsOnRestarts() {
    exists("always").dependency("workloads.web", "workloads.api").change(change("workloads.api",
        ChangeAction.RESTART));

    assertThat(plan().getAction()).isEqualTo(ChangeAction.RESTART);
  }

  @Test
  void namesEachDependencyThatRestartsIt() {
    exists("always").dependency("workloads.web", "workloads.api").dependency("workloads.web", "workloads.database")
        .dependency("workloads.web", "workloads.cache").change(change("workloads.api", ChangeAction.REPLACE))
        .change(change("workloads.database", ChangeAction.RESTART));

    assertThat(plan().getReasons()).containsExactly("workloads.api", "workloads.database");
  }

  @Test
  void restartsNothingForADependencyThatIsUpdatedOrCreated() {
    exists("always").dependency("workloads.web", "workloads.api").dependency("workloads.web", "workloads.cache")
        .change(change("workloads.api", ChangeAction.UPDATE)).change(change("workloads.cache", ChangeAction.CREATE));

    assertThat(plan()).isNull();
  }

  @Test
  void neverRestartsAOnce() {
    exists("once").dependency("workloads.web", "workloads.api").change(change("workloads.api",
        ChangeAction.REPLACE));

    assertThat(plan()).isNull();
  }

  @Test
  void restartsNothingForAReplacedDependencyOfAnotherSection() {
    exists("always").dependency("workloads.web", "artifacts.java").change(change("artifacts.java",
        ChangeAction.REPLACE));

    assertThat(plan()).isNull();
  }

  @Test
  void createsRatherThanRestartsAWorkloadThatDoesNotExist() {
    context.evaluation("workloads.web", keys("always")).dependency("workloads.web", "workloads.api").change(change(
        "workloads.api", ChangeAction.REPLACE));

    ResourceChange change = plan();

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.getReasons()).isEmpty();
  }

  @Test
  void replacesRatherThanRestartsAWorkloadWhoseKeysChanged() {
    exists("always").state("workloads.web", new ResourceState("workloads", Map.of("run", "sha256:once"), keys("once")
        .shown(), prior))
        .dependency("workloads.web", "workloads.api").change(change("workloads.api", ChangeAction.REPLACE));

    ResourceChange change = plan();

    assertThat(change.getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(change.getReasons()).containsExactly("run");
  }

  @Test
  void appliesARestartAsADeleteAndAnApply() {
    exists("always").dependency("workloads.web", "workloads.api").change(change("workloads.api",
        ChangeAction.REPLACE));

    new ApplyableResource(web, restart()).execute(context).await();

    assertThat(calls).containsExactly("delete workloads.web", "apply workloads.web");
    assertThat(context.getChange(address).getAction()).isEqualTo(ChangeAction.RESTART);
    assertThat(context.getWrites()).containsExactly("write workloads.web");
  }

  @Test
  void skipsARestartWhenNothingItDependsOnWasReplacedAtTheApply() {
    exists("always").dependency("workloads.web", "workloads.api");

    new ApplyableResource(web, restart()).execute(context).await();

    assertThat(calls).isEmpty();
    assertThat(context.getChanges()).isEmpty();
    assertThat(context.getWrites()).isEmpty();
    assertThat(context.getAttributes(address)).isEqualTo(prior);
  }
}
