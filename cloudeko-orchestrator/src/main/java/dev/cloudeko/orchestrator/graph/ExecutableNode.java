package dev.cloudeko.orchestrator.graph;

import io.vertx.core.Future;

public interface ExecutableNode extends GraphNode {

  Future<Void> execute(EvaluationContext context);
}
