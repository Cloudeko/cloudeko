package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.WaitFor;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.plan.PackageChange;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EvaluationContextImpl implements EvaluationContext {

  private final ProviderRegistry registry;
  private final State start;
  private final Map<ResourceAddress, JsonObject> attributes;
  private final KeyEvaluator keys;
  private final StateStore store;
  private final Handler<Progress> progressHandler;
  private final Map<ResourceAddress, ResourceChange> changes = new LinkedHashMap<>();
  private final Map<ResourceAddress, String> fingerprints = new LinkedHashMap<>();
  private State state;
  private Future<Void> writing = Future.succeededFuture();

  public EvaluationContextImpl(ProviderRegistry registry, State state, Map<ResourceAddress, JsonObject> attributes,
      KeyEvaluator keys, StateStore store, Handler<Progress> progressHandler) {
    this.registry = registry;
    this.start = state;
    this.state = state;
    this.attributes = new HashMap<>(attributes);
    this.keys = keys;
    this.store = store;
    this.progressHandler = progressHandler;
  }

  @Override
  public Section getSection(ResourceAddress address) {
    return registry.getSection(address.getSection());
  }

  @Override
  public ResourceState getState(ResourceAddress address) {
    return start.resourcesByAddress().get(address);
  }

  @Override
  public ResourceChange getChange(ResourceAddress address) {
    return changes.get(address);
  }

  @Override
  public Map<ResourceAddress, Location> findDependencies(Resource resource) {
    Map<ResourceAddress, Location> dependencies = new LinkedHashMap<>(keys.findDependencies(resource));
    resource.getAnnotations(WaitFor.class).forEach(waitFor -> dependencies.putIfAbsent(waitFor.address(), resource
        .getLocation()));
    return dependencies;
  }

  @Override
  public JsonObject getAttributes(ResourceAddress address) {
    return attributes.get(address);
  }

  @Override
  public void setAttributes(ResourceAddress address, JsonObject attributes) {
    if (attributes == null) {
      this.attributes.remove(address);
    } else {
      this.attributes.put(address, attributes);
    }
  }

  @Override
  public void setFingerprint(ResourceAddress address, String fingerprint) {
    fingerprints.put(address, fingerprint);
  }

  @Override
  public KeyEvaluation evaluate(Resource resource) {
    return keys.evaluate(resource, attributes);
  }

  @Override
  public void addChange(ResourceChange change) {
    changes.put(change.getAddress(), change);
  }

  @Override
  public Future<Void> write(ResourceAddress address, ResourceState resource) {
    if (store == null) {
      return Future.failedFuture(new IllegalStateException("A plan writes no state, and " + address
          + " was written."));
    }
    state = resource == null ? state.remove(address) : state.put(address, resource);
    State next = state;
    writing = writing.compose(_ -> store.write(next));
    return writing;
  }

  Future<Void> install(List<PackageChange> packages) {
    if (packages.isEmpty()) {
      return writing;
    }
    state = state.install(packages);
    State next = state;
    writing = writing.compose(_ -> store.write(next));
    return writing;
  }

  @Override
  public Handler<Progress> getProgressHandler() {
    return progressHandler;
  }

  Map<ResourceAddress, ResourceChange> getChanges() {
    return changes;
  }

  public Map<ResourceAddress, String> getFingerprints() {
    return fingerprints;
  }

  Future<State> getWritten() {
    return writing.map(_ -> state);
  }
}
