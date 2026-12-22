package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.DeleteRequest;
import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.time.Duration;
import java.util.List;

abstract class ResourceNode implements ReferenceableNode {

  private final ResourceAddress address;

  ResourceNode(ResourceAddress address) {
    this.address = address;
  }

  @Override
  public ResourceAddress getAddress() {
    return address;
  }

  Future<Void> planDeletion(EvaluationContext context) {
    long start = System.nanoTime();
    context.getProgressHandler().handle(new Progress.ResourcePlanning(address));
    ResourceState resource = context.getState(address);
    ResourceChange change = new ResourceChange()
        .setAction(ChangeAction.DELETE)
        .setAddress(address)
        .setReasons(List.of())
        .setBefore(resource.shown());
    context.addChange(change);
    context.getProgressHandler().handle(new Progress.ResourcePlanned(address, change, since(start)));
    return Future.succeededFuture();
  }

  Future<Void> delete(EvaluationContext context, ResourceChange change) {
    long start = System.nanoTime();
    context.getProgressHandler().handle(new Progress.ChangeStarted(change));
    context.addChange(change);
    JsonObject prior = context.getAttributes(address) == null ? context.getState(address).attributes()
        : context.getAttributes(address);
    DeleteRequest<JsonObject> request = new DeleteRequest<JsonObject>().setAddress(address)
        .setPrior(prior)
        .setDestroyed(true);
    return context.getSection(address)
        .delete(request)
        .compose(_ -> context.write(address, null))
        .recover(cause -> Future.failedFuture(new ApplyException(address, cause)))
        .transform(result -> report(context, change, start, result));
  }

  Future<Void> report(EvaluationContext context, ResourceChange change, long start, AsyncResult<Void> result) {
    context.getProgressHandler().handle(new Progress.ChangeFinished(change, since(start), result.cause()));
    return result.succeeded() ? Future.succeededFuture() : Future.failedFuture(result.cause());
  }

  Duration since(long start) {
    return Duration.ofNanos(System.nanoTime() - start);
  }

  List<String> findRestartCauses(EvaluationContext context, Resource resource, KeyEvaluation keys) {
    if (!(resource instanceof Workload) || !"always".equals(keys.shown().getValue("run"))) {
      return List.of();
    }
    return context.findDependencies(resource)
        .keySet()
        .stream()
        .filter(dependency -> dependency.getSection().equals(resource.getSection()) && isRestarting(context,
            dependency))
        .map(ResourceAddress::toString)
        .toList();
  }

  private boolean isRestarting(EvaluationContext context, ResourceAddress dependency) {
    ResourceChange change = context.getChange(dependency);
    return change != null && (change.getAction() == ChangeAction.REPLACE || change.getAction() == ChangeAction.RESTART);
  }
}
