package dev.cloudeko.common.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphWalker;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GraphWalkerTest {

  private final Graph<String, Void> graph = new Graph<>();
  private final List<String> started = new ArrayList<>();
  private final Map<String, Promise<Void>> running = new HashMap<>();

  private void node(String node, String... dependencies) {
    graph.add(node);
    for (String dependency : dependencies) {
      graph.connect(node, dependency, null);
    }
  }

  private Future<Void> visit(String node) {
    started.add(node);
    Promise<Void> promise = Promise.promise();
    running.put(node, promise);
    return promise.future();
  }

  private Future<Void> walk() {
    return new GraphWalker<>(graph).walk(this::visit);
  }

  @Test
  void visitsANodeOnlyAfterWhatItDependsOn() {
    node("java");
    node("web", "java");

    Future<Void> walk = walk();

    assertThat(started).containsExactly("java");
    running.get("java").complete();
    assertThat(started).containsExactly("java", "web");
    running.get("web").complete();
    assertThat(walk.succeeded()).isTrue();
  }

  @Test
  void visitsNodesThatDoNotDependOnEachOtherAtTheSameTime() {
    node("java");
    node("node");
    node("web", "java", "node");

    walk();

    assertThat(started).containsExactly("java", "node");
  }

  @Test
  void succeedsOnAnEmptyGraph() {
    assertThat(walk().succeeded()).isTrue();
    assertThat(started).isEmpty();
  }

  @Test
  void startsNoNodeAfterAFailureAndWaitsForTheNodesThatRun() {
    node("java");
    node("node");
    node("web", "java");
    node("late", "node");

    Future<Void> walk = walk();
    running.get("java").fail(new IllegalStateException("java failed"));

    assertThat(walk.isComplete()).isFalse();
    running.get("node").complete();

    assertThat(started).containsExactly("java", "node");
    assertThat(walk.cause()).hasMessage("java failed");
  }

  @Test
  void failsWithTheFirstFailure() {
    node("java");
    node("node");

    Future<Void> walk = walk();
    running.get("node").fail(new IllegalStateException("node failed"));
    running.get("java").fail(new IllegalStateException("java failed"));

    assertThat(walk.cause()).hasMessage("node failed");
  }

  @Test
  void failsWhenAVisitThrows() {
    node("java");
    node("web", "java");

    Future<Void> walk = new GraphWalker<>(graph).walk(node -> {
      started.add(node);
      throw new IllegalStateException(node + " threw");
    });

    assertThat(catchThrowable(walk::await)).hasMessage("java threw");
    assertThat(started).containsExactly("java");
  }

  @Test
  void failsOnACycleBeforeItVisitsAnything() {
    node("first");
    node("second", "first");
    graph.connect("first", "second", null);

    assertThat(walk().cause()).isInstanceOf(IllegalStateException.class).hasMessage(
        "The graph has a cycle: [first, second, first].");
    assertThat(started).isEmpty();
  }
}
