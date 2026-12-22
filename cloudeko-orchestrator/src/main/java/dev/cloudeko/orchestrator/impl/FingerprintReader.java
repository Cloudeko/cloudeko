package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.runtime.SourceWatcher;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class FingerprintReader {

  private final Project project;
  private final ProviderRegistry registry;
  private final KeyEvaluator keys;

  FingerprintReader(Project project, ProviderRegistry registry, KeyEvaluator keys) {
    this.project = project;
    this.registry = registry;
    this.keys = keys;
  }

  Future<Map<ResourceAddress, String>> read(State state) {
    Map<ResourceAddress, JsonObject> attributes = new HashMap<>();
    state.resourcesByAddress().forEach((address, resource) -> attributes.put(address, resource.attributes()));
    List<Resource> watched = project.getResources()
        .values()
        .stream()
        .filter(resource -> registry.getSection(resource.getSection()).getProvider() instanceof SourceWatcher<?>
            && keys.isCompatible(resource) && attributes.containsKey(resource.getAddress()))
        .toList();
    Map<ResourceAddress, Future<String>> fingerprints = new LinkedHashMap<>();
    try {
      for (Resource resource : watched) {
        KeyEvaluation evaluation = keys.evaluate(resource, attributes);
        if (evaluation.unknownKeys().isEmpty()) {
          fingerprints.put(resource.getAddress(), registry.getSection(resource.getSection()).fingerprint(evaluation
              .keys()));
        }
      }
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    return Future.all(List.copyOf(fingerprints.values()))
        .map(_ -> fingerprints.entrySet()
            .stream()
            .filter(entry -> entry.getValue().result() != null)
            .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().result(), (first, _) -> first,
                LinkedHashMap::new)));
  }
}
