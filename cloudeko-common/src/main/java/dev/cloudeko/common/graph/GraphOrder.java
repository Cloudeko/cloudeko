package dev.cloudeko.common.graph;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class GraphOrder<N, E> {

  private final Graph<N, E> graph;
  private final Set<N> visited = new HashSet<>();
  private final List<N> order = new ArrayList<>();
  private List<N> cycle = List.of();

  GraphOrder(Graph<N, E> graph) {
    this.graph = graph;
  }

  List<N> findCycle() {
    graph.getNodes().forEach(node -> visit(node, new LinkedHashSet<>()));
    return cycle;
  }

  List<N> getOrder() {
    if (!findCycle().isEmpty()) {
      throw new IllegalStateException("The graph has a cycle: " + cycle + ".");
    }
    return order;
  }

  private void visit(N node, LinkedHashSet<N> path) {
    if (!cycle.isEmpty() || visited.contains(node)) {
      return;
    }
    if (path.contains(node)) {
      List<N> found = new ArrayList<>(path.reversed().stream().takeWhile(step -> !step.equals(node)).toList()
          .reversed());
      found.addFirst(node);
      found.add(node);
      cycle = List.copyOf(found);
      return;
    }
    path.add(node);
    graph.getDependencies(node).forEach(dependency -> visit(dependency, path));
    path.remove(node);
    visited.add(node);
    order.add(node);
  }
}
