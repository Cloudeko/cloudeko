package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.graph.PlannableResource;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlannableResourceTest {

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider workloads = new FakeProvider(new WorkloadType(), calls);
  private final FakeEvaluationContext context = new FakeEvaluationContext().section(workloads);
  private final Workload web = new Workload("web");
  private final KeyEvaluation keys = new KeyEvaluation(new JsonObject().put("run", "always"), new JsonObject().put(
      "run", "always"), Set.of(), Map.of("run", "sha256:run"), Map.of());

  private ResourceChange plan(PlannableResource node) {
    node.execute(context).await();
    return context.getChanges().isEmpty() ? null : context.getChanges().getFirst();
  }

  @Test
  void createsAResourceThatDoesNotExist() {
    context.evaluation("workloads.web", keys);

    ResourceChange change = plan(new PlannableResource(web, false));

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.getAddress()).isEqualTo(new ResourceAddress("workloads.web"));
    assertThat(change.getReasons()).isEmpty();
    assertThat(change.getBefore()).isNull();
    assertThat(change.getAfter()).isEqualTo(new JsonObject().put("run", "always"));
    assertThat(change.getUnknownKeys()).isEmpty();
    assertThat(change.getKeyDigests()).isEqualTo(Map.of("run", "sha256:run"));
    assertThat(context.getAttributes(new ResourceAddress("workloads.web")).getString("data")).isEqualTo("/data/web");
  }

  @Test
  void changesNothingWhenNoKeyChanged() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", keys).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", Map.of("run", "sha256:run"), keys.shown(), prior));

    assertThat(plan(new PlannableResource(web, false))).isNull();
    assertThat(context.getAttributes(new ResourceAddress("workloads.web"))).isEqualTo(prior);
  }

  @Test
  void namesTheKeysThatChangedAsItsReasons() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", keys).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", Map.of("run", "sha256:other"), new JsonObject().put("run", "once"), prior));

    ResourceChange change = plan(new PlannableResource(web, false));

    assertThat(change.getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(change.getReasons()).containsExactly("run");
    assertThat(change.getBefore()).isEqualTo(new JsonObject().put("run", "once"));
    assertThat(change.getAfter()).isEqualTo(new JsonObject().put("run", "always"));
  }

  @Test
  void namesAKeyThatIsGoneAsAReason() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", keys).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", Map.of("run", "sha256:run", "dir", "sha256:dir"), new JsonObject()
            .put("run", "always").put("dir", "/srv/web"), prior));

    ResourceChange change = plan(new PlannableResource(web, false));

    assertThat(change.getReasons()).containsExactly("dir");
    assertThat(change.getBefore().getString("dir")).isEqualTo("/srv/web");
    assertThat(change.getAfter().containsKey("dir")).isFalse();
  }

  private ResourceChange planCommand(JsonArray before, JsonArray after, JsonObject jarBefore, JsonObject jarAfter) {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", new KeyEvaluation(new JsonObject().put("command", after), new JsonObject().put(
        "command", after), Set.of(), Map.of("command", "sha256:new"),
        Map.of("command", Map.of("builds.jar", jarAfter
            .getString("digest")))))
        .attributes("workloads.web", prior)
        .state("workloads.web", new ResourceState("workloads", Map.of("command", "sha256:old"), new JsonObject().put(
            "command", before), prior))
        .attributes("builds.jar", jarAfter)
        .state("builds.jar", new ResourceState("builds", Map.of(), new JsonObject(), jarBefore));
    return plan(new PlannableResource(web, false));
  }

  private ResourceChange planPendingCommand(JsonArray before, Object after, JsonObject jarAfter) {
    JsonObject prior = new JsonObject().put("pid", 7);
    Map<String, String> pending = new HashMap<>();
    pending.put("builds.jar", null);
    context.evaluation("workloads.web", new KeyEvaluation(new JsonObject(), new JsonObject().put("command", after), Set
        .of("command"), Map.of(), Map.of("command", pending)))
        .attributes("workloads.web", prior)
        .state("workloads.web", new ResourceState("workloads", Map.of("command", "sha256:old"), new JsonObject().put(
            "command", before), prior))
        .attributes("builds.jar", jarAfter)
        .state("builds.jar", new ResourceState("builds", Map.of(), new JsonObject(), new JsonObject().put("dir",
            "/cache/a").put("digest", "sha256:one")));
    return plan(new PlannableResource(web, true));
  }

  @Test
  void namesTheBuildWhoseNewDigestIsKnownAfterApply() {
    ResourceChange change = planPendingCommand(new JsonArray().add("java").add("-jar").add("/cache/a/app.jar"),
        new JsonArray().add("java").add("-jar").add("/cache/b/app.jar"), new JsonObject().put("dir", "/cache/b"));

    assertThat(change.getReasons()).containsExactly("builds.jar");
    assertThat(change.getBefore().getString("builds.jar")).isEqualTo("sha256:one");
    assertThat(change.getAfter().getString("builds.jar")).isEqualTo("(known after apply)");
  }

  @Test
  void namesTheKeyAndTheBuildWhenTheKeyWithAPendingDigestChangedOtherwiseToo() {
    ResourceChange change = planPendingCommand(new JsonArray().add("java").add("-jar").add("/cache/a/app.jar"),
        new JsonArray().add("java").add("-Xmx1g").add("-jar").add("/cache/b/app.jar"), new JsonObject().put("dir",
            "/cache/b"));

    assertThat(change.getReasons()).containsExactly("command", "builds.jar");
  }

  @Test
  void namesOnlyTheKeyWhoseValueIsKnownAfterApply() {
    ResourceChange change = planPendingCommand(new JsonArray().add("java").add("-jar").add("/cache/a/app.jar"),
        "(known after apply)", new JsonObject().put("dir", "/cache/b"));

    assertThat(change.getReasons()).containsExactly("command");
    assertThat(change.getAfter().containsKey("builds.jar")).isFalse();
  }

  @Test
  void namesTheBuildWhoseDigestAloneChangedInsteadOfTheKey() {
    JsonArray command = new JsonArray().add("java").add("-jar").add("/cache/a/app.jar");

    ResourceChange change = planCommand(command, command, new JsonObject().put("dir", "/cache/a").put("digest",
        "sha256:one"), new JsonObject().put("dir", "/cache/a").put("digest", "sha256:two"));

    assertThat(change.getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(change.getReasons()).containsExactly("builds.jar");
    assertThat(change.getBefore().getString("builds.jar")).isEqualTo("sha256:one");
    assertThat(change.getAfter().getString("builds.jar")).isEqualTo("sha256:two");
  }

  @Test
  void namesTheBuildWhoseFolderMovedWithItsDigest() {
    ResourceChange change = planCommand(new JsonArray().add("java").add("-jar").add("/cache/a/app.jar"),
        new JsonArray().add("java").add("-jar").add("/cache/b/app.jar"), new JsonObject().put("dir", "/cache/a").put(
            "digest", "sha256:one"),
        new JsonObject().put("dir", "/cache/b").put("digest", "sha256:two"));

    assertThat(change.getReasons()).containsExactly("builds.jar");
  }

  @Test
  void namesTheKeyAndTheBuildWhenTheKeyChangedOtherwiseToo() {
    ResourceChange change = planCommand(new JsonArray().add("java").add("-jar").add("/cache/a/app.jar"),
        new JsonArray().add("java").add("-Xmx1g").add("-jar").add("/cache/a/app.jar"), new JsonObject().put("dir",
            "/cache/a").put("digest", "sha256:one"),
        new JsonObject().put("dir", "/cache/a").put("digest",
            "sha256:two"));

    assertThat(change.getReasons()).containsExactly("command", "builds.jar");
  }

  @Test
  void namesOnlyTheKeyWhenTheDigestOfTheBuildIsTheSame() {
    ResourceChange change = planCommand(new JsonArray().add("java").add("-jar").add("/cache/a/app.jar"),
        new JsonArray().add("java").add("-Xmx1g").add("-jar").add("/cache/a/app.jar"), new JsonObject().put("dir",
            "/cache/a").put("digest", "sha256:one"),
        new JsonObject().put("dir", "/cache/a").put("digest",
            "sha256:one"));

    assertThat(change.getReasons()).containsExactly("command");
    assertThat(change.getAfter().containsKey("builds.jar")).isFalse();
  }

  @Test
  void replacesAResourceItIsToReplaceWhenNothingChanged() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", keys).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", Map.of("run", "sha256:run"), keys.shown(), prior));

    ResourceChange change = plan(new PlannableResource(web, true));

    assertThat(change.getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(change.getReasons()).isEmpty();
    assertThat(change.getUnknownKeys()).isEmpty();
  }

  @Test
  void forgetsTheContentDigestOfAResourceItReplaces() {
    FakeProvider artifacts = new FakeProvider(new ArtifactType(), calls);
    JsonObject prior = new JsonObject().put("dir", "/artifacts/java").put("digest", "sha256:old");
    context.section(artifacts).evaluation("artifacts.java", keys).attributes("artifacts.java", prior).state(
        "artifacts.java", new ResourceState("artifacts", Map.of("run", "sha256:run"), keys.shown(), prior));

    plan(new PlannableResource(new Artifact("java"), true));

    assertThat(context.getAttributes(new ResourceAddress("artifacts.java"))).isEqualTo(new JsonObject().put("dir",
        "/artifacts/java"));
    assertThat(prior.getString("digest")).isEqualTo("sha256:old");
  }

  @Test
  void createsAResourceItIsToReplaceWhenItDoesNotExist() {
    context.evaluation("workloads.web", keys);

    assertThat(plan(new PlannableResource(web, true)).getAction()).isEqualTo(ChangeAction.CREATE);
  }

  @Test
  void keepsTheUnknownKeysOfAChangeToBePlannedAgain() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", new KeyEvaluation(keys.keys(), keys.shown(), Set.of("command"), keys
        .digests(), Map.of())).attributes("workloads.web", prior).state("workloads.web", new ResourceState("workloads", Map.of(
            "run", "sha256:other"), keys.shown(), prior));

    assertThat(plan(new PlannableResource(web, false)).getUnknownKeys()).containsExactly("command");
  }

  @Test
  void keepsTheUnknownKeysOfAResourceThatDoesNotExist() {
    context.evaluation("workloads.web", new KeyEvaluation(keys.keys(), keys.shown(), Set.of("command"), keys
        .digests(), Map.of()));

    assertThat(plan(new PlannableResource(web, false)).getUnknownKeys()).containsExactly("command");
  }

  @Test
  void takesTheKeysBeforeFromTheStateAndNeverASensitiveAttribute() {
    FakeProvider secrets = new FakeProvider(new SecretType(), calls);
    JsonObject prior = new JsonObject().put("value", "hunter2");
    context.section(secrets).evaluation("secrets.password", keys).attributes("secrets.password", prior).state(
        "secrets.password", new ResourceState("secrets", Map.of("run", "sha256:other"), new JsonObject().put("value",
            "(sensitive)"), prior));

    ResourceChange change = plan(new PlannableResource(new Secret("password"), false));

    assertThat(change.getBefore()).isEqualTo(new JsonObject().put("value", "(sensitive)"));
    assertThat(change.toJson().encode()).doesNotContain("hunter2");
  }

  @Test
  void hasNoKeysBeforeWhenTheStateHoldsNone() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", keys).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", Map.of("run", "sha256:other"), null, prior));

    ResourceChange change = plan(new PlannableResource(web, false));

    assertThat(change.getAction()).isEqualTo(ChangeAction.REPLACE);
    assertThat(change.getBefore()).isNull();
  }

  @Test
  void failsWithTheErrorOfItsKeysAndPlansNothing() {
    ProjectException failure = new ProjectException(new Location("cloudeko.yaml", 3, 5), "a key fails.");
    context.failure("workloads.web", failure);

    assertThat(catchThrowable(() -> new PlannableResource(web, false).execute(context).await())).isSameAs(failure);
    assertThat(context.getChanges()).isEmpty();
    assertThat(calls).isEmpty();
    assertThat(context.getProgressHandler().getCalls()).containsExactly("planning workloads.web");
  }

  @Test
  void tellsItsProgressHandlerThatItStartsThenWhatItPlannedAndHowLongItTook() {
    context.evaluation("workloads.web", keys);

    plan(new PlannableResource(web, false));

    assertThat(context.getProgressHandler().getEvents()).satisfiesExactly(
        planning -> assertThat(planning).isEqualTo(new Progress.ResourcePlanning(new ResourceAddress(
            "workloads.web"))),
        planned -> assertThat(planned).isInstanceOfSatisfying(Progress.ResourcePlanned.class, resource -> {
          assertThat(resource.address()).isEqualTo(new ResourceAddress("workloads.web"));
          assertThat(resource.change()).isSameAs(context.getChanges().getFirst());
          assertThat(resource.took()).isPositive();
        }));
  }

  @Test
  void tellsItsProgressHandlerThatNothingChanged() {
    JsonObject prior = new JsonObject().put("pid", 7);
    context.evaluation("workloads.web", keys).attributes("workloads.web", prior).state("workloads.web",
        new ResourceState("workloads", Map.of("run", "sha256:run"), keys.shown(), prior));

    plan(new PlannableResource(web, false));

    assertThat(context.getProgressHandler().getCalls()).containsExactly("planning workloads.web",
        "planned workloads.web");
  }

  @Test
  void isTheNodeOfItsResource() {
    PlannableResource node = new PlannableResource(web, false);

    assertThat(node.getAddress()).isEqualTo(new ResourceAddress("workloads.web"));
    assertThat(node.getResource()).isSameAs(web);
  }

  @Test
  void keepsTheFingerprintOfAResourceWhoseKeysAreKnown() {
    context.evaluation("workloads.web", keys);

    plan(new PlannableResource(web, false));

    assertThat(context.getFingerprints()).isEmpty();
  }
}
