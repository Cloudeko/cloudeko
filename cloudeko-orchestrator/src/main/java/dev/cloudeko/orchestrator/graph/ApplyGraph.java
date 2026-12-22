package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphWalker;
import dev.cloudeko.model.Location;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Future;
import java.util.Objects;

public final class ApplyGraph {

  private final Graph<GraphNode, Location> graph;
  private final Plan plan;

  ApplyGraph(Graph<GraphNode, Location> graph, Plan plan) {
    this.graph = graph;
    this.plan = plan;
  }

  public Future<ApplyResult> walk(EvaluationContextImpl context) {
    return new GraphWalker<>(graph)
        .walk(node -> node instanceof ExecutableNode executable ? executable.execute(context)
            : Future.succeededFuture())
        .compose(_ -> context.install(plan.getPackages()))
        .compose(_ -> context.getWritten())
        .map(written -> new ApplyResult()
            .setChanges(plan.getChanges()
                .stream()
                .map(ResourceChange::getAddress)
                .map(context.getChanges()::get)
                .filter(Objects::nonNull)
                .toList())
            .setSerial(written.serial()));
  }

  public Graph<GraphNode, Location> getGraph() {
    return graph;
  }
}
