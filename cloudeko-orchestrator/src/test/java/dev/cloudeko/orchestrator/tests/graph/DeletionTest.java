package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.orchestrator.graph.ApplyException;
import dev.cloudeko.orchestrator.graph.DestroyableResource;
import dev.cloudeko.orchestrator.graph.ExecutableNode;
import dev.cloudeko.orchestrator.graph.OrphanResource;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class DeletionTest {

  private final List<String> calls = new ArrayList<>();
  private final FakeProvider secrets = new FakeProvider(new SecretType(), calls);
  private final ResourceAddress address = new ResourceAddress("secrets.password");
  private final JsonObject attributes = new JsonObject().put("value", "hunter2");
  private final FakeEvaluationContext context = new FakeEvaluationContext().section(secrets).state(
      "secrets.password", new ResourceState("secrets", Map.of(), new JsonObject().put("value",
          "(sensitive)"), attributes));
  private final ResourceChange deletion = new ResourceChange()
      .setAction(ChangeAction.DELETE)
      .setAddress(address)
      .setReasons(List.of());

  static Stream<Function<ResourceChange, ExecutableNode>> nodes() {
    return Stream.of(change -> new DestroyableResource(new Secret("password"), change),
        change -> new OrphanResource(new ResourceAddress("secrets.password"), change));
  }

  @ParameterizedTest
  @MethodSource("nodes")
  void plansTheDeletionOfWhatTheStateHoldsWithItsKeysBefore(
      Function<ResourceChange, ExecutableNode> nodes) {
    nodes.apply(null).execute(context).await();

    assertThat(context.getChanges()).singleElement().satisfies(planned -> {
      assertThat(planned.getAction()).isEqualTo(ChangeAction.DELETE);
      assertThat(planned.getAddress()).isEqualTo(address);
      assertThat(planned.getReasons()).isEmpty();
      assertThat(planned.getBefore().getString("value")).isEqualTo("(sensitive)");
      assertThat(planned.getAfter()).isNull();
      assertThat(planned.toJson().encode()).doesNotContain("hunter2");
    });
    assertThat(calls).isEmpty();
    assertThat(context.getProgressHandler().getCalls()).containsExactly("planning secrets.password",
        "planned secrets.password DELETE");
  }

  @ParameterizedTest
  @MethodSource("nodes")
  void deletesItsResourceThenRemovesItFromTheState(Function<ResourceChange, ExecutableNode> nodes) {
    nodes.apply(deletion).execute(context).await();

    assertThat(calls).containsExactly("delete secrets.password");
    assertThat(context.getWrites()).containsExactly("remove secrets.password");
    assertThat(context.getChanges()).containsExactly(deletion);
    assertThat(context.getProgressHandler().getCalls()).containsExactly("change started secrets.password DELETE",
        "change finished secrets.password");
  }

  @ParameterizedTest
  @MethodSource("nodes")
  void failsNamingItsResourceWhenTheStateIsNotWritten(Function<ResourceChange, ExecutableNode> nodes) {
    context.failWrites();

    Throwable failure = catchThrowable(() -> nodes.apply(deletion).execute(context).await());

    assertThat(failure).isInstanceOf(ApplyException.class).hasMessage(
        "secrets.password failed: the fake fails to write secrets.password");
    assertThat(context.getProgressHandler().getCalls()).containsExactly("change started secrets.password DELETE",
        "change finished secrets.password: secrets.password failed: the fake fails to write secrets.password");
  }

  @ParameterizedTest
  @MethodSource("nodes")
  void isTheNodeOfItsAddress(Function<ResourceChange, ExecutableNode> nodes) {
    ExecutableNode node = nodes.apply(null);

    assertThat(node.getAddress()).isEqualTo(address);
  }

  @ParameterizedTest
  @MethodSource("nodes")
  void destroysItsResourceForGood(Function<ResourceChange, ExecutableNode> nodes) {
    nodes.apply(deletion).execute(context).await();

    assertThat(secrets.isDestroyed("secrets.password")).isTrue();
  }

  @ParameterizedTest
  @MethodSource("nodes")
  void deletesWithTheAttributesTheContextKnows(Function<ResourceChange, ExecutableNode> nodes) {
    JsonObject current = new JsonObject().put("value", "rotated");
    context.attributes("secrets.password", current);

    nodes.apply(deletion).execute(context).await();

    assertThat(secrets.getDeleted("secrets.password")).isEqualTo(current);
  }
}
