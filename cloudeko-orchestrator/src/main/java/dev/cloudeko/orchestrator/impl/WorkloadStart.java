package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphWalker;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.WaitFor;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.DeleteRequest;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class WorkloadStart {

  private final String environment;
  private final Project project;
  private final ProviderRegistry registry;
  private final State state;
  private final Map<ResourceAddress, JsonObject> current;
  private final KeyEvaluator keys;
  private final Map<ResourceAddress, JsonObject> attributes = new HashMap<>();

  WorkloadStart(String environment, Project project, ProviderRegistry registry, State state,
      Map<ResourceAddress, JsonObject> current, KeyEvaluator keys) {
    this.environment = environment;
    this.project = project;
    this.registry = registry;
    this.state = state;
    this.current = current;
    this.keys = keys;
    state.resourcesByAddress().forEach((address, stored) -> attributes.put(address, stored.attributes()));
    attributes.putAll(current);
  }

  Future<Void> startAll() {
    List<ResourceAddress> workloads = state.resourcesByAddress()
        .entrySet()
        .stream()
        .filter(entry -> entry.getValue().section().equals("workloads"))
        .map(Map.Entry::getKey)
        .toList();
    Graph<ResourceAddress, Location> graph = new Graph<>();
    workloads.forEach(graph::add);
    try {
      for (ResourceAddress address : workloads) {
        findDependencies(address).forEach((dependency, location) -> {
          if (workloads.contains(dependency)) {
            graph.connect(address, dependency, location);
          }
        });
      }
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    return new GraphWalker<>(graph).walk(this::start);
  }

  Future<Void> start(ResourceAddress address) {
    if (current.containsKey(address)) {
      return Future.succeededFuture();
    }
    return evaluate(address).compose(evaluation -> launch(address, evaluation));
  }

  Future<Void> restart(ResourceAddress address) {
    Future<KeyEvaluation> evaluation = evaluate(address);
    return evaluation.compose(_ -> registry.getSection(address.getSection())
        .delete(new DeleteRequest<JsonObject>().setAddress(address).setPrior(stored(address).attributes())))
        .compose(_ -> launch(address, evaluation.result()));
  }

  private Future<Void> launch(ResourceAddress address, KeyEvaluation evaluation) {
    Section section = registry.getSection(address.getSection());
    return section.apply(new ApplyRequest<Object, JsonObject>()
        .setAddress(address)
        .setPrior(stored(address).attributes())
        .setSpecification(evaluation.keys())
        .setKeyDigests(evaluation.digests())).mapEmpty();
  }

  private Future<KeyEvaluation> evaluate(ResourceAddress address) {
    ResourceState stored = stored(address);
    Resource resource = project.getResources().get(address);
    if (stored == null) {
      return Future.failedFuture(new IllegalStateException("The state of the environment " + environment
          + " has no " + address + ". Apply it first."));
    }
    if (resource == null || !keys.isCompatible(resource)) {
      return Future.failedFuture(new IllegalStateException(address + " is in the state, and the project does not "
          + "have it for the target " + keys.getTarget() + ". Apply first."));
    }
    KeyEvaluation evaluation;
    try {
      evaluation = keys.evaluate(resource, attributes);
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    if (!evaluation.unknownKeys().isEmpty()) {
      return Future.failedFuture(new IllegalStateException(address + " has keys that read attributes the state "
          + "does not have: " + String.join(", ", evaluation.unknownKeys().stream().sorted().toList()) + "."));
    }
    Set<String> changed = evaluation.changedKeys(stored.keyDigests());
    if (!changed.isEmpty()) {
      return Future.failedFuture(new IllegalStateException(address + " has keys that changed since the last apply: "
          + String.join(", ", changed.stream().sorted().toList()) + ". Apply first."));
    }
    return Future.succeededFuture(evaluation);
  }

  private Map<ResourceAddress, Location> findDependencies(ResourceAddress address) {
    Resource resource = project.getResources().get(address);
    if (resource == null || !keys.isCompatible(resource)) {
      return Map.of();
    }
    Map<ResourceAddress, Location> dependencies = new LinkedHashMap<>(keys.findDependencies(resource));
    resource.getAnnotations(WaitFor.class).forEach(waitFor -> dependencies.putIfAbsent(waitFor.address(), resource
        .getLocation()));
    return dependencies;
  }

  private ResourceState stored(ResourceAddress address) {
    return state.resourcesByAddress().get(address);
  }
}
