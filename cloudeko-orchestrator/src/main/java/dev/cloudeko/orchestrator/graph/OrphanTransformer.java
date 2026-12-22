package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.state.State;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

public final class OrphanTransformer implements GraphTransformer<GraphNode, Location> {

  private final Project project;
  private final KeyEvaluator keys;
  private final State state;
  private final Function<ResourceAddress, GraphNode> nodes;

  public OrphanTransformer(Project project, KeyEvaluator keys, State state, Function<ResourceAddress, GraphNode> nodes) {
    this.project = project;
    this.keys = keys;
    this.state = state;
    this.nodes = nodes;
  }

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    List<GraphNode> orphans = state.resourcesByAddress()
        .keySet()
        .stream()
        .filter(this::isOrphan)
        .map(nodes)
        .filter(Objects::nonNull)
        .toList();
    orphans.forEach(graph::addFirst);
  }

  private boolean isOrphan(ResourceAddress address) {
    Resource resource = project.getResources().get(address);
    return resource == null || !keys.isCompatible(resource);
  }
}
