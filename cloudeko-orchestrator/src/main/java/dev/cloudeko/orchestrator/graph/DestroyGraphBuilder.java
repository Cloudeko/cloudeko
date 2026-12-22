package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import java.util.List;

public final class DestroyGraphBuilder extends BaseGraphBuilder<DestroyGraphBuilder, PlanGraph> {

  public DestroyGraphBuilder(KeyEvaluator keys) {
    super(keys);
  }

  @Override
  List<GraphTransformer<GraphNode, Location>> transformers() {
    ProjectTransformer resources = new ProjectTransformer(getProject(), getKeys(),
        resource -> new DestroyableResource(resource, null));
    OrphanTransformer orphans = new OrphanTransformer(getProject(), getKeys(), getState(),
        address -> new OrphanResource(address, null));
    OnlyTransformer only = new OnlyTransformer(getOnly(), getOnly(), getState(), getKeys().getTarget());
    return List.of(resources, orphans, references(), only, new StateTransformer(getState()),
        new DestroyEdgeTransformer(), new ReductionTransformer());
  }

  @Override
  PlanGraph newGraph(Graph<GraphNode, Location> graph) {
    return new PlanGraph(graph, getState(), getKeys().getTarget(), getOnly().isEmpty());
  }
}
