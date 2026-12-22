package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.ResourceAddress;
import java.util.LinkedHashSet;
import java.util.Set;

public final class NeededTransformer implements GraphTransformer<GraphNode, Location> {

  private final Set<ResourceAddress> needed;

  public NeededTransformer(Set<ResourceAddress> needed) {
    this.needed = needed;
  }

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    Set<GraphNode> reached = new LinkedHashSet<>();
    for (GraphNode node : graph.getOrder().reversed()) {
      if (needed.contains(node.getAddress()) || graph.getDependents(node).stream().anyMatch(reached::contains)) {
        reached.add(node);
      }
    }
    graph.getNodes().stream().filter(node -> !reached.contains(node)).toList().forEach(graph::remove);
  }
}
