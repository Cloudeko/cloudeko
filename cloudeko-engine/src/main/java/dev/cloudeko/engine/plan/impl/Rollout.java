package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.ApplyResult;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.plan.internal.ApplyException;
import dev.cloudeko.engine.plan.internal.PlannedChanges;
import dev.cloudeko.engine.plan.internal.ResourceChange;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.store.internal.ResourceState;
import dev.cloudeko.engine.store.internal.State;
import dev.cloudeko.engine.store.internal.StateStore;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One apply: the deletions first, then every other change as soon as what it depends on is applied. Each resource
 * writes the state when it is done, one write after the other.
 */
final class Rollout {

  private final Config config;
  private final KeyEvaluator evaluator;
  private final ResourceGraph graph;
  private final ProviderRegistry registry;
  private final StateStore store;
  private final PlannedChanges changes;
  private State state;
  private Future<Void> writing = Future.succeededFuture();
  private final Map<String, Change> appliedByAddress = new HashMap<>();

  Rollout(Config config, KeyEvaluator evaluator, ResourceGraph graph, ProviderRegistry registry, StateStore store,
      State state, PlannedChanges changes) {
    this.config = config;
    this.evaluator = evaluator;
    this.graph = graph;
    this.registry = registry;
    this.store = store;
    this.state = state;
    this.changes = changes;
  }

  Future<ApplyResult> start() {
    return deleteResources().compose(_ -> changeResources()).compose(_ -> writing).map(_ -> new ApplyResult()
        .setChanges(changes.changes().stream().map(change -> appliedByAddress.get(change.change().getAddress()))
            .filter(Objects::nonNull).toList())
        .setSerial(state.serial()));
  }

  private Future<Void> deleteResources() {
    Future<Void> orphans = Future.succeededFuture();
    Map<String, Future<Void>> deletions = new LinkedHashMap<>();
    for (ResourceChange change : changes.changes()) {
      String address = change.change().getAddress();
      if (change.change().getAction() != ChangeAction.DELETE) {
        continue;
      }
      if (graph.getOrder().contains(address)) {
        List<Future<Void>> dependents = new ArrayList<>(graph.getDependents(address).stream().map(deletions::get)
            .filter(Objects::nonNull).toList());
        dependents.add(orphans);
        deletions.put(address, Future.all(dependents).compose(_ -> deleteResource(change)));
      } else {
        orphans = orphans.compose(_ -> deleteResource(change));
        deletions.put(address, orphans);
      }
    }
    return Future.join(new ArrayList<>(deletions.values())).mapEmpty();
  }

  private Future<Void> changeResources() {
    Map<String, ResourceChange> changesByAddress = new HashMap<>();
    changes.changes().stream().filter(change -> change.change().getAction() != ChangeAction.DELETE).forEach(
        change -> changesByAddress.put(change.change().getAddress(), change));
    Map<String, Future<JsonObject>> applied = new LinkedHashMap<>();
    for (String address : graph.getOrder()) {
      ResourceChange change = changesByAddress.get(address);
      if (change == null) {
        applied.put(address, Future.succeededFuture(changes.attributesByAddress().get(address)));
      } else {
        List<Future<JsonObject>> dependencies = graph.getDependencies(address).stream().map(applied::get).toList();
        applied.put(address, Future.all(dependencies).compose(_ -> changeResource(change, applied)));
      }
    }
    return Future.join(new ArrayList<>(applied.values())).mapEmpty();
  }

  private Future<JsonObject> changeResource(ResourceChange change, Map<String, Future<JsonObject>> applied) {
    String address = change.change().getAddress();
    Resource resource = config.resourcesByAddress().get(address);
    Map<String, JsonObject> attributesByAddress = new HashMap<>();
    graph.getDependencies(address).stream().filter(dependency -> applied.get(dependency).result() != null).forEach(
        dependency -> attributesByAddress.put(dependency, applied.get(dependency).result()));
    if (changes.attributesByAddress().containsKey(address)) {
      attributesByAddress.put(address, changes.attributesByAddress().get(address));
    }
    EvaluatedKeys keys;
    try {
      keys = evaluator.evaluate(resource, attributesByAddress);
    } catch (ConfigException e) {
      return Future.failedFuture(new ApplyException(address, e));
    }
    if (!keys.unknownKeys().isEmpty()) {
      return Future.failedFuture(new ApplyException(address, new ConfigException(resource.location(), address
          + " reads attributes that are still unknown in " + String.join(", ", keys.unknownKeys()) + ".")));
    }
    Provider provider = registry.getProvider(change.section());
    JsonObject prior = change.prior();
    Future<ChangeAction> action = change.isReplanned() ? provider.plan(address, prior, keys.keys(), keys.changedKeys(
        state.resourcesByAddress().get(address).keyDigests())).map(PlannedChange::action)
        : Future.succeededFuture(
            change.change().getAction());
    return action.compose(planned -> {
      if (planned == null) {
        return Future.succeededFuture(prior);
      }
      appliedByAddress.put(address, new Change(change.change().toJson()).setAction(planned));
      Future<JsonObject> done = switch (planned) {
        case CREATE -> provider.apply(address, null, keys.keys());
        case UPDATE -> provider.apply(address, prior, keys.keys());
        case REPLACE -> provider.delete(address, prior).compose(_ -> provider.apply(address, prior, keys.keys()));
        case DELETE -> throw new IllegalStateException("A deletion of " + address + " is among the other changes.");
      };
      return done.compose(attributes -> write(address, new ResourceState(change.section(), keys.digests(), registry
          .getSchema(change.section()).strip(attributes))).map(attributes));
    }).recover(cause -> Future.failedFuture(new ApplyException(address, cause)));
  }

  private Future<Void> deleteResource(ResourceChange change) {
    String address = change.change().getAddress();
    appliedByAddress.put(address, change.change());
    return registry.getProvider(change.section()).delete(address, change.prior()).compose(_ -> write(address, null))
        .recover(cause -> Future.failedFuture(new ApplyException(address, cause)));
  }

  /**
   * Writes the state with a resource changed, or removed when it is {@code null}, after every earlier write.
   */
  private Future<Void> write(String address, ResourceState resource) {
    state = resource == null ? state.remove(address) : state.put(address, resource);
    State next = state;
    writing = writing.compose(_ -> store.write(next));
    return writing;
  }
}
