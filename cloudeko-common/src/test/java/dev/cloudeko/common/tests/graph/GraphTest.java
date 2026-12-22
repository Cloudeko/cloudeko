package dev.cloudeko.common.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.graph.Graph;
import java.util.List;
import org.junit.jupiter.api.Test;

class GraphTest {

  private final Graph<String, Integer> graph = new Graph<>();

  private void add(String node, Object... dependenciesAndLabels) {
    if (!graph.getNodes().contains(node)) {
      graph.add(node);
    }
    for (int index = 0; index < dependenciesAndLabels.length; index += 2) {
      String dependency = (String) dependenciesAndLabels[index];
      if (!graph.getNodes().contains(dependency)) {
        graph.add(dependency);
      }
      graph.connect(node, dependency, (Integer) dependenciesAndLabels[index + 1]);
    }
  }

  @Test
  void putsWhatANodeDependsOnBeforeIt() {
    add("frontend", "weather", 20);
    add("weather", "java", 10);

    assertThat(graph.getOrder()).containsExactly("java", "weather", "frontend");
  }

  @Test
  void keepsTheOrderTheNodesWereAddedInOtherwise() {
    add("node");
    add("java");
    add("routes");

    assertThat(graph.getOrder()).containsExactly("node", "java", "routes");
  }

  @Test
  void addsANodeBeforeTheOthers() {
    add("node");
    add("java");
    graph.addFirst("routes");

    assertThat(graph.getOrder()).containsExactly("routes", "node", "java");
  }

  @Test
  void failsToAddANodeItHasAlready() {
    add("java");

    assertThat(catchThrowable(() -> graph.add("java"))).isInstanceOf(IllegalArgumentException.class).hasMessage(
        "The graph has the node java already.");
    assertThat(catchThrowable(() -> graph.addFirst("java"))).isInstanceOf(IllegalArgumentException.class);
    assertThat(graph.getNodes()).containsExactly("java");
  }

  @Test
  void givesTheDependenciesAndTheDependentsOfANode() {
    add("java");
    add("weather", "java", 10);
    add("migrate", "java", 12);

    assertThat(graph.getDependencies("weather")).containsExactly("java");
    assertThat(graph.getDependencies("java")).isEmpty();
    assertThat(graph.getDependents("java")).containsExactly("weather", "migrate");
    assertThat(graph.getDependents("weather")).isEmpty();
  }

  @Test
  void keepsTheFirstLabelOfAnEdge() {
    add("weather", "java", 10);
    add("weather", "java", 11);

    assertThat(graph.getLabel("weather", "java")).isEqualTo(10);
    assertThat(graph.getLabel("java", "weather")).isNull();
  }

  @Test
  void removesANodeWithItsEdges() {
    add("java");
    add("weather", "java", 10);
    add("frontend", "weather", 20);

    graph.remove("weather");

    assertThat(graph.getNodes()).containsExactly("java", "frontend");
    assertThat(graph.getDependents("java")).isEmpty();
    assertThat(graph.getDependencies("frontend")).isEmpty();
  }

  @Test
  void disconnectsANodeFromADependency() {
    add("weather", "java", 10);

    graph.disconnect("weather", "java");

    assertThat(graph.getDependencies("weather")).isEmpty();
    assertThat(graph.getDependents("java")).isEmpty();
    assertThat(graph.getLabel("weather", "java")).isNull();
  }

  @Test
  void reordersItsNodes() {
    add("java");
    add("node");

    graph.reorder(List.of("node", "java"));

    assertThat(graph.getNodes()).containsExactly("node", "java");
  }

  @Test
  void failsToReorderToAnOrderWithoutEachOfItsNodesOnce() {
    add("java");
    add("node");

    assertThat(catchThrowable(() -> graph.reorder(List.of("java")))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The order [java] does not have each node of the graph exactly once.");
    assertThat(catchThrowable(() -> graph.reorder(List.of("java", "java")))).isInstanceOf(
        IllegalArgumentException.class);
    assertThat(graph.getNodes()).containsExactly("java", "node");
  }

  @Test
  void findsNoCycleInAGraphWithoutOne() {
    add("weather", "java", 10);

    assertThat(graph.findCycle()).isEmpty();
    assertThat(new Graph<String, Integer>().findCycle()).isEmpty();
  }

  @Test
  void findsACycleOfTwoFromItsFirstNode() {
    add("first", "second", 14);
    add("second", "first", 20);

    assertThat(graph.findCycle()).containsExactly("first", "second", "first");
  }

  @Test
  void findsACycleOfThreeBehindAnotherNode() {
    add("start", "a", 5);
    add("a", "b", 10);
    add("b", "c", 15);
    add("c", "a", 20);

    assertThat(graph.findCycle()).containsExactly("a", "b", "c", "a");
  }

  @Test
  void findsANodeThatDependsOnItself() {
    add("loop", "loop", 7);

    assertThat(graph.findCycle()).containsExactly("loop", "loop");
  }

  @Test
  void failsToOrderAGraphWithACycle() {
    add("first", "second", 14);
    add("second", "first", 20);

    assertThat(catchThrowable(graph::getOrder)).isInstanceOf(IllegalStateException.class).hasMessage(
        "The graph has a cycle: [first, second, first].");
  }

  @Test
  void ordersADiamond() {
    add("java");
    add("a", "java", 1);
    add("b", "java", 2);
    add("c", "a", 3, "b", 4);

    assertThat(graph.getOrder()).containsExactly("java", "a", "b", "c");
  }

  @Test
  void givesNodesThatCannotBeChanged() {
    add("java", "node", 1);

    assertThat(catchThrowable(() -> graph.getNodes().add("x"))).isInstanceOf(UnsupportedOperationException.class);
    assertThat(catchThrowable(() -> graph.getDependencies("java").clear())).isInstanceOf(
        UnsupportedOperationException.class);
    assertThat(catchThrowable(() -> graph.getDependents("node").clear())).isInstanceOf(
        UnsupportedOperationException.class);
  }
}
