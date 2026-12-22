package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Set;

public final class ApplyableResource extends ResourceNode implements ExecutableNode, ReferencingNode {

  private final Resource resource;
  private final ResourceChange change;

  public ApplyableResource(Resource resource, ResourceChange change) {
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
    long start = System.nanoTime();
    context.getProgressHandler().handle(new Progress.ChangeStarted(change));
    Section section = context.getSection(getAddress());
    JsonObject prior = context.getAttributes(getAddress());
    Future<KeyEvaluation> keys = predict(context, section, prior).compose(_ -> evaluate(context));
    return keys.compose(known -> plan(context, section, prior, known))
        .compose(action -> apply(context, section, prior, action, keys.result()))
        .recover(cause -> Future.failedFuture(new ApplyException(getAddress(), cause)))
        .transform(result -> report(context, change, start, result));
  }

  private Future<Void> predict(EvaluationContext context, Section section, JsonObject prior) {
    if (prior != null) {
      return Future.succeededFuture();
    }
    KeyEvaluation keys;
    try {
      keys = context.evaluate(resource);
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    if (keys.unknownKeys().isEmpty()) {
      return Future.succeededFuture();
    }
    PlanRequest<Object, JsonObject> request = new PlanRequest<Object, JsonObject>()
        .setAddress(getAddress())
        .setSpecification(keys.keys())
        .setChangedKeys(Set.of())
        .setKeyDigests(keys.digests());
    return section.plan(request).compose(response -> remember(context, response.getStatus()));
  }

  private Future<KeyEvaluation> evaluate(EvaluationContext context) {
    KeyEvaluation keys;
    try {
      keys = context.evaluate(resource);
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    if (!keys.unknownKeys().isEmpty()) {
      return Future.failedFuture(new ProjectException(resource.getLocation(), getAddress()
          + " has keys that read attributes that are still unknown: " + String.join(", ", keys.unknownKeys()
              .stream()
              .sorted()
              .toList())
          + "."));
    }
    List<String> changed = change.getKeyDigests()
        .keySet()
        .stream()
        .filter(key -> !change.getKeyDigests().get(key).equals(keys.digests().get(key)))
        .sorted()
        .toList();
    if (!changed.isEmpty()) {
      return Future.failedFuture(new IllegalStateException(getAddress() + " has keys that changed since the plan: "
          + String.join(", ", changed) + ". Plan again."));
    }
    return Future.succeededFuture(keys);
  }

  private Future<ChangeAction> plan(EvaluationContext context, Section section, JsonObject prior,
      KeyEvaluation keys) {
    if (change.getAction() == ChangeAction.RESTART) {
      return Future.succeededFuture(findRestartCauses(context, resource, keys).isEmpty() ? null
          : ChangeAction.RESTART);
    }
    if (change.getAction() == ChangeAction.CREATE || change.getUnknownKeys().isEmpty()) {
      return Future.succeededFuture(change.getAction());
    }
    ResourceState stored = context.getState(getAddress());
    PlanRequest<Object, JsonObject> request = new PlanRequest<Object, JsonObject>()
        .setAddress(getAddress())
        .setPrior(prior)
        .setSpecification(keys.keys())
        .setChangedKeys(keys.changedKeys(stored == null ? null : stored.keyDigests()))
        .setKeyDigests(keys.digests());
    return section.plan(request).map(PlanResponse::getAction);
  }

  private Future<Void> apply(EvaluationContext context, Section section, JsonObject prior, ChangeAction action,
      KeyEvaluation keys) {
    if (action == null) {
      context.setAttributes(getAddress(), prior);
      return Future.succeededFuture();
    }
    context.addChange(new ResourceChange(change.toJson()).setAction(action));
    ApplyRequest<Object, JsonObject> request = new ApplyRequest<Object, JsonObject>()
        .setAddress(getAddress())
        .setSpecification(keys.keys())
        .setKeyDigests(keys.digests());
    DeleteRequest<JsonObject> deletion = new DeleteRequest<JsonObject>().setAddress(getAddress()).setPrior(prior);
    Future<ApplyResponse<JsonObject>> applied = switch (action) {
      case CREATE -> section.apply(request);
      case UPDATE -> section.apply(request.setPrior(prior));
      case REPLACE, RESTART -> section.delete(deletion).compose(_ -> section.apply(request.setPrior(prior)));
      case DELETE -> Future.failedFuture(new IllegalStateException("A deletion of " + getAddress()
          + " is among the other changes."));
    };
    return applied.compose(response -> context.write(getAddress(), new ResourceState(getAddress().getSection(), keys
        .digests(), keys.shown(), section.strip(response.getStatus()))))
        .compose(_ -> remember(context, applied.result().getStatus()));
  }

  private Future<Void> remember(EvaluationContext context, JsonObject attributes) {
    context.setAttributes(getAddress(), attributes);
    return Future.succeededFuture();
  }
}
