package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.runtime.PackRequest;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.Map;

final class FileFinder {

  private final Project project;
  private final ProviderRegistry registry;
  private final KeyEvaluator keys;

  FileFinder(Project project, ProviderRegistry registry, KeyEvaluator keys) {
    this.project = project;
    this.registry = registry;
    this.keys = keys;
  }

  Future<Map<String, String>> find(ResourceAddress address, State state) {
    Resource resource = project.getResources().get(address);
    ResourceState stored = state.resourcesByAddress().get(address);
    if (resource == null || !keys.isCompatible(resource) || stored == null) {
      return Future.failedFuture(new IllegalArgumentException(address + " is not a resource in the state of the "
          + "environment, so it has no files."));
    }
    Map<ResourceAddress, JsonObject> attributes = new HashMap<>();
    state.resourcesByAddress().forEach((applied, known) -> attributes.put(applied, known.attributes()));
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
    return registry.getSection(address.getSection()).pack(new PackRequest<Object, JsonObject>()
        .setAddress(address)
        .setSpecification(evaluation.keys())
        .setStatus(stored.attributes()));
  }
}
