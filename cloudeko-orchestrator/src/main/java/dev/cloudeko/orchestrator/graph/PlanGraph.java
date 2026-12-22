package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphWalker;
import dev.cloudeko.model.Location;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import java.util.Objects;

public final class PlanGraph {

  private final Graph<GraphNode, Location> graph;
  private final State state;
  private final Target target;
  private final boolean isDestroy;

  PlanGraph(Graph<GraphNode, Location> graph, State state, Target target, boolean isDestroy) {
    this.graph = graph;
    this.state = state;
    this.target = target;
    this.isDestroy = isDestroy;
  }

  public Future<Plan> walk(EvaluationContextImpl context) {
    return new GraphWalker<>(graph)
        .walk(node -> node instanceof ExecutableNode executable ? executable.execute(context)
            : Future.succeededFuture())
        .map(_ -> new Plan()
            .setSerial(state.serial())
            .setEnvironment(target.getLabels().get("env"))
            .setTarget(target)
            .setDestroy(isDestroy)
            .setChanges(graph.getOrder()
                .stream()
                .map(GraphNode::getAddress)
                .map(context.getChanges()::get)
                .filter(Objects::nonNull)
                .toList()));
  }

  public Graph<GraphNode, Location> getGraph() {
    return graph;
  }
}
