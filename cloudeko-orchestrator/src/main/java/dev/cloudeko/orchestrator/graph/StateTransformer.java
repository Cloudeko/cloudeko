package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.orchestrator.state.State;

public final class StateTransformer implements GraphTransformer<GraphNode, Location> {

  private final State state;

  public StateTransformer(State state) {
    this.state = state;
  }

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    graph.getNodes()
        .stream()
        .filter(node -> !state.resourcesByAddress().containsKey(node.getAddress()))
        .toList()
        .forEach(graph::remove);
  }
}
