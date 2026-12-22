package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ReductionTransformer implements GraphTransformer<GraphNode, Location> {

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    for (GraphNode node : graph.getNodes()) {
      for (GraphNode dependency : List.copyOf(graph.getDependencies(node))) {
        if (graph.getDependencies(node).stream().filter(other -> other != dependency).anyMatch(other -> reaches(graph,
            other, dependency))) {
          graph.disconnect(node, dependency);
        }
      }
    }
  }

  private boolean reaches(Graph<GraphNode, Location> graph, GraphNode from, GraphNode to) {
    Deque<GraphNode> pending = new ArrayDeque<>(List.of(from));
    Set<GraphNode> seen = new HashSet<>();
    while (!pending.isEmpty()) {
      GraphNode node = pending.removeFirst();
      if (node == to) {
        return true;
      }
      if (seen.add(node)) {
        pending.addAll(graph.getDependencies(node));
      }
    }
    return false;
  }
}
