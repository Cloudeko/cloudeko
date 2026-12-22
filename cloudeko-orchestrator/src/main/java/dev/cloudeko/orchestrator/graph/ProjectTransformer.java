package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import java.util.Objects;
import java.util.function.Function;

public final class ProjectTransformer implements GraphTransformer<GraphNode, Location> {

  private final Project project;
  private final KeyEvaluator keys;
  private final Function<Resource, GraphNode> nodes;

  public ProjectTransformer(Project project, KeyEvaluator keys, Function<Resource, GraphNode> nodes) {
    this.project = project;
    this.keys = keys;
    this.nodes = nodes;
  }

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    project.getResources()
        .values()
        .stream()
        .filter(keys::isCompatible)
        .map(nodes)
        .filter(Objects::nonNull)
        .forEach(graph::add);
  }
}
