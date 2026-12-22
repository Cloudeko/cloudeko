package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.WaitFor;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class ReferenceTransformer implements GraphTransformer<GraphNode, Location> {

  private final Project project;
  private final KeyEvaluator keys;

  public ReferenceTransformer(Project project, KeyEvaluator keys) {
    this.project = project;
    this.keys = keys;
  }

  @Override
  public void transform(Graph<GraphNode, Location> graph) {
    Map<ResourceAddress, GraphNode> nodes = new HashMap<>();
    graph.getNodes().forEach(node -> nodes.put(node.getAddress(), node));
    for (GraphNode node : graph.getNodes()) {
      if (node instanceof ReferencingNode referencing) {
        findDependencies(referencing.getResource()).forEach((address, location) -> {
          if (nodes.get(address) instanceof ReferenceableNode dependency) {
            graph.connect(node, dependency, location);
          }
        });
      }
    }
    List<GraphNode> cycle = graph.findCycle();
    if (!cycle.isEmpty()) {
      throw new ProjectException(graph.getLabel(cycle.get(0), cycle.get(1)), "a cycle: " + IntStream.range(0, cycle
          .size() - 1)
          .mapToObj(index -> describe(graph, cycle.get(index), cycle.get(index + 1)))
          .collect(Collectors.joining(", ")) + ".");
    }
  }

  private Map<ResourceAddress, Location> findDependencies(Resource resource) {
    Map<ResourceAddress, Location> dependencies = new LinkedHashMap<>(keys.findDependencies(resource));
    for (WaitFor waitFor : resource.getAnnotations(WaitFor.class)) {
      Resource waited = project.getResources().get(waitFor.address());
      if (waited == null || !keys.isCompatible(waited)) {
        throw new ProjectException(resource.getLocation(), resource.getAddress() + ".wait_for names " + waitFor
            .address() + ", which does not exist for the target " + keys.getTarget() + ".");
      }
      dependencies.putIfAbsent(waitFor.address(), resource.getLocation());
    }
    return dependencies;
  }

  private String describe(Graph<GraphNode, Location> graph, GraphNode node, GraphNode dependency) {
    Location location = graph.getLabel(node, dependency);
    return node.getAddress() + " refers to " + dependency.getAddress() + (location == null ? ""
        : " at line " + location.line());
  }
}
