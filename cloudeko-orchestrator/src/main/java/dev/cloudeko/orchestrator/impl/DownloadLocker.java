package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluatorImpl;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.LockRequest;
import dev.cloudeko.runtime.ResourceLocker;
import io.vertx.core.Future;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class DownloadLocker {

  private final Project project;
  private final Map<String, ProviderRegistry> registries;
  private final Map<String, Future<ArtifactLock>> downloads = new HashMap<>();

  DownloadLocker(Project project, Map<String, ProviderRegistry> registries) {
    this.project = project;
    this.registries = registries;
  }

  Future<ArtifactLock> lock(List<Target> targets) {
    List<Future<ArtifactLock>> locks = new ArrayList<>();
    try {
      targets.forEach(target -> locks.addAll(lock(target)));
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
    return Future.all(locks).map(_ -> {
      ArtifactLock merged = new ArtifactLock();
      locks.forEach(lock -> lock.result().getDigests().forEach(merged::put));
      return merged;
    });
  }

  private List<Future<ArtifactLock>> lock(Target target) {
    EnvironmentDefinition definition = project.getEnvironments().get(target.getLabels().get("env"));
    ProviderRegistry registry = registries.get(definition.name());
    KeyEvaluator keys = new KeyEvaluatorImpl(project, registry.getSections(), target, definition.values(), null);
    List<Future<ArtifactLock>> locks = new ArrayList<>();
    for (Resource resource : project.getResources().values()) {
      Section section = registry.getSection(resource.getSection());
      if (keys.isCompatible(resource) && section.getProvider() instanceof ResourceLocker<?>) {
        KeyEvaluation evaluation = keys.evaluate(resource, Map.of());
        LockRequest<Object> request = new LockRequest<>()
            .setAddress(resource.getAddress())
            .setSpecification(evaluation.keys())
            .setUnknownKeys(evaluation.unknownKeys());
        locks.add(downloads.computeIfAbsent(resource.getSection() + evaluation.shown() + evaluation.unknownKeys(),
            _ -> section.lock(request)));
      }
    }
    return locks;
  }
}
