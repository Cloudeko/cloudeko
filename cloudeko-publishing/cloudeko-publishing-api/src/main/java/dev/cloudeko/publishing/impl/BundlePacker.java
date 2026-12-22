package dev.cloudeko.publishing.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import io.vertx.core.Future;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class BundlePacker {

  private static final List<String> SECTIONS = List.of("artifacts", "builds");

  private final Project project;
  private final Environment environment;

  BundlePacker(Project project, Environment environment) {
    this.project = project;
    this.environment = environment;
  }

  Future<Plan> plan() {
    return environment.plan().needed(findResources(SECTIONS)).update();
  }

  Future<Map<String, String>> pack(String section) {
    if (!SECTIONS.contains(section)) {
      return Future.failedFuture(new IllegalArgumentException("A bundle has no files of the section " + section
          + ". It has only the files of artifacts and builds."));
    }
    List<Future<Map<String, String>>> files = findResources(List.of(section)).stream().map(environment::files)
        .toList();
    return Future.all(files).map(_ -> {
      Map<String, String> merged = new TreeMap<>();
      files.forEach(found -> merged.putAll(found.result()));
      return merged;
    });
  }

  private List<ResourceAddress> findResources(List<String> sections) {
    Map<String, String> target = environment.getTarget().getLabels();
    return project.getResources()
        .values()
        .stream()
        .filter(resource -> sections.contains(resource.getSection()) && (resource.getWhen() == null || resource
            .getWhen()
            .matches(target)))
        .map(Resource::getAddress)
        .toList();
  }
}
