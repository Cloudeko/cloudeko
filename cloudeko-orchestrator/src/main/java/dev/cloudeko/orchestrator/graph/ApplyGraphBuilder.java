package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Future;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ApplyGraphBuilder extends BaseGraphBuilder<ApplyGraphBuilder, ApplyGraph> {

  private final Map<ResourceAddress, ResourceChange> changes = new HashMap<>();
  private Plan plan;

  public ApplyGraphBuilder(KeyEvaluator keys) {
    super(keys);
  }

  public ApplyGraphBuilder plan(Plan plan) {
    this.plan = plan;
    changes.clear();
    plan.getChanges().forEach(change -> changes.put(change.getAddress(), change));
    return this;
  }

  @Override
  public Future<ApplyGraph> build() {
    if (plan == null) {
      return Future.failedFuture(new IllegalStateException("An apply graph needs a plan, and has no plan."));
    }
    if (getState() != null && getState().serial() != plan.getSerial()) {
      return Future.failedFuture(new IllegalStateException("The state changed since the plan: its serial is "
          + getState().serial() + ", and the plan was made at " + plan.getSerial() + "."));
    }
    return super.build();
  }

  @Override
  List<GraphTransformer<GraphNode, Location>> transformers() {
    ProjectTransformer resources = new ProjectTransformer(getProject(), getKeys(), this::newNode);
    OrphanTransformer orphans = new OrphanTransformer(getProject(), getKeys(), getState(),
        address -> changes.containsKey(address) ? new OrphanResource(address, changes.get(address)) : null);
    return List.of(resources, orphans, references(), new DestroyEdgeTransformer(), new ReductionTransformer());
  }

  @Override
  ApplyGraph newGraph(Graph<GraphNode, Location> graph) {
    return new ApplyGraph(graph, plan);
  }

  private GraphNode newNode(Resource resource) {
    ResourceChange change = changes.get(resource.getAddress());
    if (change == null) {
      return null;
    }
    return change.getAction() == ChangeAction.DELETE ? new DestroyableResource(resource, change)
        : new ApplyableResource(resource, change);
  }
}
