package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.graph.ApplyException;
import dev.cloudeko.orchestrator.graph.ApplyableResource;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ApplyableResourceTest {

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider workloads = new FakeProvider(new WorkloadType(), calls);
  private final FakeEvaluationContext context = new FakeEvaluationContext().section(workloads);
  private final Workload web = new Workload("web");
  private final ResourceAddress address = new ResourceAddress("workloads.web");
  private final KeyEvaluation keys = new KeyEvaluation(new JsonObject().put("run", "always"), new JsonObject().put(
      "run", "always"), Set.of(), Map.of("run", "sha256:run"), Map.of());
  private final JsonObject prior = new JsonObject().put("data", "/data/web").put("pid", 7);

  private ResourceChange change(ChangeAction action, JsonObject before, boolean isReplanned) {
    if (before != null) {
      context.attributes("workloads.web", before);
    }
    return new ResourceChange()
        .setAction(action)
        .setAddress(address)
        .setReasons(List.of())
        .setBefore(before)
        .setUnknownKeys(isReplanned ? Set.of("command") : Set.of())
        .setKeyDigests(isReplanned ? Map.of() : keys.digests());
  }

  @Test
  void createsAResourceAndWritesItsState() {
    context.evaluation("workloads.web", keys);

    new ApplyableResource(web, change(ChangeAction.CREATE, null, false)).execute(context).await();

    assertThat(calls).containsExactly("apply workloads.web");
    assertThat(workloads.getPrior("workloads.web")).isNull();
    assertThat(workloads.getKeys("workloads.web")).isEqualTo(keys.keys());
    assertThat(context.getWrites()).containsExactly("write workloads.web");
    assertThat(context.getWritten().get(address)).isEqualTo(new ResourceState("workloads", keys.digests(),
        keys.shown(), context.getAttributes(address)));
    assertThat(context.getAttributes(address).getLong("pid")).isEqualTo(1000);
    assertThat(context.getChanges()).extracting(ResourceChange::getAction).containsExactly(
        ChangeAction.CREATE);
  }

  @Test
  void updatesAResourceFromItsPrior() {
    context.evaluation("workloads.web", keys);

    new ApplyableResource(web, change(ChangeAction.UPDATE, prior, false)).execute(context).await();

    assertThat(calls).containsExactly("apply workloads.web");
    assertThat(workloads.getPrior("workloads.web")).isEqualTo(prior);
  }

  @Test
  void deletesAResourceItReplacesBeforeItAppliesIt() {
    context.evaluation("workloads.web", keys);

    new ApplyableResource(web, change(ChangeAction.REPLACE, prior, false)).execute(context).await();

    assertThat(calls).containsExactly("delete workloads.web", "apply workloads.web");
    assertThat(workloads.getPrior("workloads.web")).isEqualTo(prior);
  }

  @Test
  void destroysNothingItReplaces() {
    context.evaluation("workloads.web", keys);

    new ApplyableResource(web, change(ChangeAction.REPLACE, prior, false)).execute(context).await();

    assertThat(calls).containsExactly("delete workloads.web", "apply workloads.web");
    assertThat(workloads.isDestroyed("workloads.web")).isFalse();
  }

  @Test
  void writesNoSensitiveAttributeToTheState() {
    context.section(new FakeProvider(new SecretType(), calls)).evaluation("secrets.password", keys);
    ResourceChange create = new ResourceChange()
        .setAction(ChangeAction.CREATE)
        .setAddress(new ResourceAddress("secrets.password"))
        .setReasons(List.of())
        .setKeyDigests(keys.digests());

    new ApplyableResource(new Secret("password"), create).execute(context).await();

    assertThat(context.getWritten().get(new ResourceAddress("secrets.password")).attributes()).isEqualTo(
        new JsonObject());
    assertThat(context.getAttributes(new ResourceAddress("secrets.password")).getString("value")).isEqualTo(
        "hunter2");
  }

  @Test
  void failsOnAKeyThatIsStillUnknown() {
    context.evaluation("workloads.web", new KeyEvaluation(keys.keys(), keys.shown(), Set.of("command", "env"), keys
        .digests(), Map.of()));

    Throwable failure = catchThrowable(() -> new ApplyableResource(web, change(ChangeAction.CREATE, null, false))
        .execute(context).await());

    assertThat(failure).isInstanceOf(ApplyException.class).hasMessage("workloads.web failed: workloads.web has keys "
        + "that read attributes that are still unknown: command, env.");
    assertThat(((ApplyException) failure).getAddress()).isEqualTo(address);
    assertThat(calls).isEmpty();
    assertThat(context.getWrites()).isEmpty();
  }

  @Test
  void failsWithTheErrorOfItsKeys() {
    context.failure("workloads.web", new ProjectException(new Location("cloudeko.yaml", 3, 5), "a key fails."));

    assertThat(catchThrowable(() -> new ApplyableResource(web, change(ChangeAction.CREATE, null, false)).execute(
        context).await())).isInstanceOf(ApplyException.class).hasMessage(
            "workloads.web failed: cloudeko.yaml:3:5: a key fails.");
  }

  @Test
  void failsWithTheFailureOfItsProvider() {
    context.evaluation("workloads.web", keys);
    workloads.fail("workloads.web");

    Throwable failure = catchThrowable(() -> new ApplyableResource(web, change(ChangeAction.CREATE, null, false))
        .execute(context).await());

    assertThat(failure).isInstanceOf(ApplyException.class).hasMessage(
        "workloads.web failed: the fake fails to apply workloads.web");
    assertThat(context.getWrites()).isEmpty();
  }

  @Test
  void failsWhenItsStateIsNotWritten() {
    context.evaluation("workloads.web", keys).failWrites();

    assertThat(catchThrowable(() -> new ApplyableResource(web, change(ChangeAction.CREATE, null, false)).execute(
        context).await())).isInstanceOf(ApplyException.class).hasMessage(
            "workloads.web failed: the fake fails to write workloads.web");
  }

  @Test
  void plansAChangeAgainAndLeavesTheResourceWhenNothingChanged() {
    context.evaluation("workloads.web", keys).state("workloads.web", new ResourceState("workloads", Map.of("run",
        "sha256:run"), keys.shown(), prior));

    new ApplyableResource(web, change(ChangeAction.REPLACE, prior, true)).execute(context).await();

    assertThat(calls).isEmpty();
    assertThat(context.getChanges()).isEmpty();
    assertThat(context.getWrites()).isEmpty();
    assertThat(context.getAttributes(address)).isEqualTo(prior);
  }

  @Test
  void plansAChangeAgainAndAppliesWhatItsProviderPlans() {
    context.evaluation("workloads.web", keys).state("workloads.web", new ResourceState("workloads", Map.of("run",
        "sha256:other"), keys.shown(), prior));

    new ApplyableResource(web, change(ChangeAction.UPDATE, prior, true)).execute(context).await();

    assertThat(calls).containsExactly("delete workloads.web", "apply workloads.web");
    assertThat(context.getChanges()).extracting(ResourceChange::getAction).containsExactly(
        ChangeAction.REPLACE);
  }

  @Test
  void tellsItsProgressHandlerWhenItStartsAndFinishesWithHowLongItTook() {
    context.evaluation("workloads.web", keys);
    ResourceChange created = change(ChangeAction.CREATE, null, false);

    new ApplyableResource(web, created).execute(context).await();

    assertThat(context.getProgressHandler().getEvents()).satisfiesExactly(
        started -> assertThat(started).isEqualTo(new Progress.ChangeStarted(created)),
        finished -> assertThat(finished).isInstanceOfSatisfying(Progress.ChangeFinished.class, change -> {
          assertThat(change.change()).isSameAs(created);
          assertThat(change.took()).isPositive();
          assertThat(change.failure()).isNull();
        }));
  }

  @Test
  void tellsItsProgressHandlerWhyItFailed() {
    context.evaluation("workloads.web", keys);
    workloads.fail("workloads.web");

    catchThrowable(() -> new ApplyableResource(web, change(ChangeAction.CREATE, null, false)).execute(context)
        .await());

    assertThat(context.getProgressHandler().getCalls()).containsExactly("change started workloads.web CREATE",
        "change finished workloads.web: workloads.web failed: the fake fails to apply workloads.web");
  }

  @Test
  void failsOnAKnownKeyThatChangedSinceThePlan() {
    context.evaluation("workloads.web", new KeyEvaluation(keys.keys(), keys.shown(), Set.of(), Map.of("run",
        "sha256:other"), Map.of()));

    Throwable failure = catchThrowable(() -> new ApplyableResource(web, change(ChangeAction.CREATE, null, false))
        .execute(context)
        .await());

    assertThat(failure).isInstanceOf(ApplyException.class)
        .hasMessage("workloads.web failed: workloads.web has keys that changed since the plan: run. Plan again.");
    assertThat(calls).isEmpty();
  }
}
