package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.plan.Target;
import java.util.LinkedHashSet;
import java.util.Set;

public final class OnlyTransformer implements GraphTransformer<GraphNode, Location> {

  private final Set<ResourceAddress> only;
  private final Set<ResourceAddress> named;
  private final State state;
  private final Target target;

  public OnlyTransformer(Set<ResourceAddress> only, Set<ResourceAddress> named, State state, Target target) {
    this.only = only;
    this.named = named;
    this.state = state;
    this.target = target;
  }

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    Set<ResourceAddress> addresses = new LinkedHashSet<>();
    graph.getNodes().forEach(node -> addresses.add(node.getAddress()));
    for (ResourceAddress address : named) {
      if (!addresses.contains(address) && !state.resourcesByAddress().containsKey(address)) {
        throw new IllegalArgumentException(address + " is neither a resource of the target " + target
            + " nor in the state.");
      }
    }
    if (only.isEmpty()) {
      return;
    }
    Set<GraphNode> reached = new LinkedHashSet<>();
    for (GraphNode node : graph.getOrder()) {
      if (only.contains(node.getAddress()) || graph.getDependencies(node).stream().anyMatch(reached::contains)) {
        reached.add(node);
      }
    }
    graph.getNodes().stream().filter(node -> !reached.contains(node)).toList().forEach(graph::remove);
  }
}
