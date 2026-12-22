package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import io.vertx.core.Future;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class PlannableResource extends ResourceNode implements ExecutableNode, ReferencingNode {

  private static final String UNKNOWN = "(known after apply)";

  private final Resource resource;
  private final boolean isReplaced;

  public PlannableResource(Resource resource, boolean isReplaced) {
    super(resource.getAddress());
    this.resource = resource;
    this.isReplaced = isReplaced;
  }

  @Override
  public Resource getResource() {
    return resource;
  }

  @Override
  public Future<Void> execute(EvaluationContext context) {
    long start = System.nanoTime();
    context.getProgressHandler().handle(new Progress.ResourcePlanning(getAddress()));
    JsonObject prior = context.getAttributes(getAddress());
    KeyEvaluation keys;
    List<String> restarts;
    try {
      keys = context.evaluate(resource);
      restarts = findRestartCauses(context, resource, keys);
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    ResourceState stored = prior == null ? null : context.getState(getAddress());
    Set<String> changedKeys = keys.changedKeys(stored == null ? null : stored.keyDigests());
    Section section = context.getSection(getAddress());
    Future<String> fingerprint = keys.unknownKeys().isEmpty() ? section.fingerprint(keys.keys())
        : Future.succeededFuture();
    PlanRequest<Object, JsonObject> request = new PlanRequest<Object, JsonObject>()
        .setAddress(getAddress())
        .setPrior(prior)
        .setSpecification(keys.keys())
        .setChangedKeys(changedKeys)
        .setKeyDigests(keys.digests());
    return fingerprint.compose(read -> remember(context, read))
        .compose(_ -> section.plan(request))
        .compose(response -> record(context, prior, stored, keys, changedKeys, restarts, response, start));
  }

  private Future<Void> remember(EvaluationContext context, String fingerprint) {
    if (fingerprint != null) {
      context.setFingerprint(getAddress(), fingerprint);
    }
    return Future.succeededFuture();
  }

  private Future<Void> record(EvaluationContext context, JsonObject prior, ResourceState stored, KeyEvaluation keys,
      Set<String> changedKeys, List<String> restarts, PlanResponse<JsonObject> response, long start) {
    boolean isForced = isReplaced && prior != null;
    ChangeAction planned = isForced ? ChangeAction.REPLACE : response.getAction();
    boolean isRestart = planned == null && prior != null && !restarts.isEmpty();
    ChangeAction action = isRestart ? ChangeAction.RESTART : planned;
    ResourceChange change = null;
    if (action != null) {
      change = newChange(context, stored, keys, action, isRestart ? restarts : List.copyOf(changedKeys), isForced);
      context.addChange(change);
    }
    context.setAttributes(getAddress(), attributes(isRestart ? prior : response.getStatus(), isForced));
    context.getProgressHandler().handle(new Progress.ResourcePlanned(getAddress(), change, since(start)));
    return Future.succeededFuture();
  }

  private ResourceChange newChange(EvaluationContext context, ResourceState stored, KeyEvaluation keys,
      ChangeAction action, List<String> reasons, boolean isForced) {
    JsonObject before = stored == null || stored.shown() == null ? null : stored.shown().copy();
    JsonObject after = keys.shown().copy();
    boolean isExplained = action == ChangeAction.UPDATE || action == ChangeAction.REPLACE;
    return new ResourceChange()
        .setAction(action)
        .setAddress(getAddress())
        .setReasons(action == ChangeAction.CREATE ? List.of()
            : isExplained && before != null ? explain(context, keys, before, after, reasons) : reasons)
        .setBefore(before)
        .setAfter(after)
        .setUnknownKeys(isForced ? Set.of() : keys.unknownKeys())
        .setKeyDigests(keys.digests());
  }

  private List<String> explain(EvaluationContext context, KeyEvaluation keys, JsonObject before, JsonObject after,
      List<String> changedKeys) {
    List<String> reasons = new ArrayList<>();
    for (String key : changedKeys) {
      List<ResourceAddress> moved = UNKNOWN.equals(after.getValue(key)) || !before.containsKey(key) ? List.of()
          : keys.contentDigests().getOrDefault(key, Map.of()).keySet().stream()
              .map(ResourceAddress::new)
              .filter(address -> context.getState(address) != null && context.getAttributes(address) != null
                  && !Objects.equals(context.getState(address).attributes().getString("digest"), context
                      .getAttributes(address).getString("digest")))
              .toList();
      if (moved.isEmpty() || !isCausedBy(context, moved, before.getValue(key), after.getValue(key))) {
        reasons.add(key);
      }
      for (ResourceAddress address : moved) {
        if (!reasons.contains(address.toString())) {
          reasons.add(address.toString());
          before.put(address.toString(), context.getState(address).attributes().getString("digest"));
          after.put(address.toString(), Objects.requireNonNullElse(context.getAttributes(address)
              .getString("digest"), UNKNOWN));
        }
      }
    }
    return reasons;
  }

  private boolean isCausedBy(EvaluationContext context, List<ResourceAddress> moved, Object before, Object after) {
    String text = Json.encode(before);
    for (ResourceAddress address : moved) {
      JsonObject prior = context.getState(address).attributes();
      JsonObject current = context.getAttributes(address);
      for (String name : prior.fieldNames()) {
        if (prior.getValue(name) instanceof String old && current.getValue(name) instanceof String now) {
          String encodedOld = Json.encode(old);
          String encodedNow = Json.encode(now);
          text = text.replace(encodedOld.substring(1, encodedOld.length() - 1), encodedNow.substring(1, encodedNow
              .length() - 1));
        }
      }
    }
    return text.equals(Json.encode(after));
  }

  private JsonObject attributes(JsonObject attributes, boolean isForced) {
    if (!isForced || !resource.getAttributes().containsKey("digest")) {
      return attributes;
    }
    JsonObject copy = attributes.copy();
    copy.remove("digest");
    return copy;
  }
}
