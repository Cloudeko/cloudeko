package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Future;

public final class OrphanResource extends ResourceNode implements ExecutableNode, DestroyingNode {

  private final ResourceChange change;

  public OrphanResource(ResourceAddress address, ResourceChange change) {
    super(address);
    this.change = change;
  }

  @Override
  public Future<Void> execute(EvaluationContext context) {
    return change == null ? planDeletion(context) : delete(context, change);
  }
}
