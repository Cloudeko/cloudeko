package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class PlanGraphBuilder extends BaseGraphBuilder<PlanGraphBuilder, PlanGraph> {

  private Set<ResourceAddress> replace = Set.of();
  private Set<ResourceAddress> needed;

  public PlanGraphBuilder(KeyEvaluator keys) {
    super(keys);
  }

  public PlanGraphBuilder replace(Set<ResourceAddress> replace) {
    this.replace = Set.copyOf(replace);
    return this;
  }

  public PlanGraphBuilder needed(Set<ResourceAddress> needed) {
    this.needed = Set.copyOf(needed);
    return this;
  }

  @Override
  List<GraphTransformer<GraphNode, Location>> transformers() {
    Set<ResourceAddress> named = new LinkedHashSet<>(getOnly());
    named.addAll(replace);
    if (needed != null) {
      named.addAll(needed);
    }
    ProjectTransformer resources = new ProjectTransformer(getProject(), getKeys(), resource -> new PlannableResource(
        resource, replace.contains(resource.getAddress())));
    OrphanTransformer orphans = new OrphanTransformer(getProject(), getKeys(), getState(),
        address -> new OrphanResource(address, null));
    OnlyTransformer only = new OnlyTransformer(getOnly(), named, getState(), getKeys().getTarget());
    if (needed == null) {
      return List.of(resources, orphans, references(), only, new ReductionTransformer());
    }
    return List.of(resources, orphans, references(), only, new NeededTransformer(needed), new ReductionTransformer());
  }

  @Override
  PlanGraph newGraph(Graph<GraphNode, Location> graph) {
    return new PlanGraph(graph, getState(), getKeys().getTarget(), false);
  }
}
