package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import java.util.ArrayList;
import java.util.List;

public final class DestroyEdgeTransformer implements GraphTransformer<GraphNode, Location> {

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    List<GraphNode> order = new ArrayList<>(graph.getOrder());
    List<GraphNode> destroyed = order.stream().filter(node -> node instanceof DestroyingNode
        && node instanceof ReferencingNode).toList();
    List<List<GraphNode>> edges = destroyed.stream().flatMap(node -> graph.getDependencies(node).stream().filter(
        destroyed::contains).map(dependency -> List.of(node, dependency))).toList();
    edges.forEach(edge -> graph.disconnect(edge.get(0), edge.get(1)));
    edges.forEach(edge -> graph.connect(edge.get(1), edge.get(0), null));
    List<GraphNode> reversed = new ArrayList<>(destroyed.reversed());
    order.replaceAll(node -> destroyed.contains(node) ? reversed.removeFirst() : node);
    graph.reorder(order);
    List<GraphNode> deletions = order.stream().filter(DestroyingNode.class::isInstance).toList();
    List<GraphNode> orphans = deletions.stream().filter(node -> !destroyed.contains(node)).toList();
    for (int index = 1; index < orphans.size(); index++) {
      graph.connect(orphans.get(index), orphans.get(index - 1), null);
    }
    for (GraphNode node : order) {
      if (!(node instanceof DestroyingNode)) {
        deletions.forEach(deletion -> graph.connect(node, deletion, null));
      } else if (destroyed.contains(node)) {
        orphans.forEach(orphan -> graph.connect(node, orphan, null));
      }
    }
  }
}
