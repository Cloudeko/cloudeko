package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.Resource;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Future;

public final class DestroyableResource extends ResourceNode implements ExecutableNode, DestroyingNode, ReferencingNode {

  private final Resource resource;
  private final ResourceChange change;

  public DestroyableResource(Resource resource, ResourceChange change) {
    super(resource.getAddress());
    this.resource = resource;
    this.change = change;
  }

  @Override
  public Resource getResource() {
    return resource;
  }

  @Override
  public Future<Void> execute(EvaluationContext context) {
    return change == null ? planDeletion(context) : delete(context, change);
  }
}
