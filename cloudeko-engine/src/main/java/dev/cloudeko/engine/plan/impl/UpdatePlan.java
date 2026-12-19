package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.plan.internal.PlanScope;
import dev.cloudeko.engine.plan.internal.PlannedChanges;
import dev.cloudeko.engine.plan.internal.ResourceChange;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import dev.cloudeko.engine.store.internal.ResourceState;
import dev.cloudeko.engine.store.internal.State;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One update plan: it reads every resource of the state, then plans each resource of the graph as soon as the
 * resources it depends on are planned.
 */
final class UpdatePlan {

  private final Config config;
  private final KeyEvaluator evaluator;
  private final ResourceGraph graph;
  private final ProviderRegistry registry;
  private final State state;
  private final PlanScope scope;
  private final Set<String> planned;

  UpdatePlan(Config config, KeyEvaluator evaluator, ResourceGraph graph, ProviderRegistry registry, State state,
      PlanScope scope) {
    this.config = config;
    this.evaluator = evaluator;
    this.graph = graph;
    this.registry = registry;
    this.state = state;
    this.scope = scope;
    this.planned = scope.only().isEmpty() ? Set.copyOf(graph.getOrder()) : graph.reach(scope.only());
  }

  /**
   * @param deletions the deletions of the resources the config no longer has, which apply first
   */
  Future<PlannedChanges> plan(Map<String, Node> values, List<ResourceChange> deletions) {
    List<String> addresses = new ArrayList<>(state.resourcesByAddress().keySet());
    List<Future<JsonObject>> reads = addresses.stream().map(address -> registry.getProvider(state
        .resourcesByAddress().get(address).section()).read(address, state.resourcesByAddress().get(address)
            .attributes()))
        .toList();
    return Future.all(reads).compose(_ -> {
      Map<String, JsonObject> current = new HashMap<>();
      for (int index = 0; index < addresses.size(); index++) {
        if (reads.get(index).result() != null) {
          current.put(addresses.get(index), reads.get(index).result());
        }
      }
      return planGraph(current);
    }).map(resources -> collect(values, deletions, resources));
  }

  private Future<Map<String, Future<PlannedResource>>> planGraph(Map<String, JsonObject> current) {
    Map<String, Future<PlannedResource>> resources = new LinkedHashMap<>();
    for (String address : graph.getOrder()) {
      List<Future<PlannedResource>> dependencies = graph.getDependencies(address).stream().map(resources::get)
          .toList();
      resources.put(address, Future.all(dependencies).compose(_ -> planResource(address, current, resources)));
    }
    return Future.all(new ArrayList<>(resources.values())).map(resources);
  }

  private PlannedChanges collect(Map<String, Node> values, List<ResourceChange> deletions,
      Map<String, Future<PlannedResource>> resources) {
    List<ResourceChange> changes = new ArrayList<>(deletions);
    Map<String, JsonObject> attributesByAddress = new HashMap<>();
    resources.forEach((address, resource) -> {
      if (resource.result().change() != null) {
        changes.add(resource.result().change());
      }
      if (resource.result().attributes() != null) {
        attributesByAddress.put(address, resource.result().attributes());
      }
    });
    return new PlannedChanges(state.serial(), values, changes, attributesByAddress);
  }

  private Future<PlannedResource> planResource(String address, Map<String, JsonObject> current,
      Map<String, Future<PlannedResource>> resources) {
    JsonObject prior = current.get(address);
    if (!planned.contains(address)) {
      return Future.succeededFuture(new PlannedResource(prior, null));
    }
    Resource resource = config.resourcesByAddress().get(address);
    Map<String, JsonObject> attributesByAddress = new HashMap<>();
    graph.getDependencies(address).stream().filter(dependency -> resources.get(dependency).result()
        .attributes() != null).forEach(dependency -> attributesByAddress.put(dependency, resources.get(dependency)
            .result().attributes()));
    if (prior != null) {
      attributesByAddress.put(address, prior);
    }
    EvaluatedKeys keys;
    try {
      keys = evaluator.evaluate(resource, attributesByAddress);
    } catch (ConfigException e) {
      return Future.failedFuture(e);
    }
    ResourceState stored = prior == null ? null : state.resourcesByAddress().get(address);
    Set<String> changedKeys = keys.changedKeys(stored == null ? null : stored.keyDigests());
    return registry.getProvider(resource.section()).plan(address, prior, keys.keys(), changedKeys).map(
        plannedChange -> toPlannedResource(resource, prior, keys, changedKeys, plannedChange));
  }

  private PlannedResource toPlannedResource(Resource resource, JsonObject prior, EvaluatedKeys keys,
      Set<String> changedKeys, PlannedChange plannedChange) {
    ChangeAction action = plannedChange.action();
    boolean isForced = prior != null && scope.replace().contains(resource.address());
    if (isForced) {
      action = ChangeAction.REPLACE;
    }
    if (action == null) {
      return new PlannedResource(plannedChange.attributes(), null);
    }
    TypeSchema schema = registry.getSchema(resource.section());
    Change change = new Change().setAction(action).setAddress(resource.address()).setReasons(
        action == ChangeAction.CREATE ? List.of() : List.copyOf(changedKeys)).setBefore(
            prior == null ? null
                : schema.mask(prior))
        .setAfter(keys.shown());
    JsonObject attributes = plannedChange.attributes();
    if (isForced && schema.attributes().getJsonObject("properties").containsKey("digest")) {
      attributes = attributes.copy();
      attributes.remove("digest");
    }
    return new PlannedResource(attributes, new ResourceChange(change, resource.section(), prior, prior != null
        && !isForced && !keys.unknownKeys().isEmpty()));
  }

  /**
   * @param attributes the attributes known before the apply, or {@code null} when none is
   * @param change its change, or {@code null} when nothing changes
   */
  private record PlannedResource(JsonObject attributes, ResourceChange change) {
  }
}
