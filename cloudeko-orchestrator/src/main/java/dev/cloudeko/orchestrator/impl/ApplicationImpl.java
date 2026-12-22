package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.orchestrator.evaluation.ProjectValidator;
import dev.cloudeko.orchestrator.evaluation.ProjectValidatorImpl;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ApplicationImpl implements ApplicationInternal {

  private final Vertx vertx;
  private final OrchestratorOptions options;
  private final Project project;
  private final Map<String, ProviderRegistry> registries;
  private final ProjectValidator validator;
  private final Target machine;
  private final Map<String, EnvironmentImpl> environments = new LinkedHashMap<>();

  ApplicationImpl(Vertx vertx, OrchestratorOptions options, Project project, Map<String, ProviderRegistry> registries) {
    this.vertx = vertx;
    this.options = options;
    this.project = project;
    this.registries = registries;
    this.validator = new ProjectValidatorImpl(project, registries.values().iterator().next().getSections());
    String os = System.getProperty("os.name").toLowerCase();
    String arch = switch (System.getProperty("os.arch")) {
      case "amd64", "x86_64" -> "x64";
      case "aarch64" -> "arm64";
      case String other -> other;
    };
    this.machine = new Target().addLabel("os", os.startsWith("windows") ? "windows" : os).addLabel("arch", arch);
    for (EnvironmentDefinition definition : project.getEnvironments().values()) {
      environments.put(definition.name(), new EnvironmentImpl(this, definition, registries.get(definition.name())));
    }
  }

  @Override
  public String getName() {
    return project.getName();
  }

  @Override
  public String getVersion() {
    return project.getVersion();
  }

  @Override
  public List<Target> getTargets() {
    return project.getTargets().stream().map(labels -> new Target().setLabels(labels)).toList();
  }

  @Override
  public Future<Void> validate() {
    Map<String, Section> sections = registries.values().iterator().next().getSections();
    for (Resource resource : project.getResources().values()) {
      if (!sections.containsKey(resource.getSection())) {
        return Future.failedFuture(new ProjectException(resource.getLocation(), "no provider owns the section "
            + resource.getSection() + "."));
      }
    }
    return Future.all(findTargets().stream().map(validator::validate).toList()).mapEmpty();
  }

  @Override
  public Environment environment(String name) {
    EnvironmentImpl environment = environments.get(name);
    if (environment == null) {
      throw new IllegalArgumentException("The project has no environment " + name + ".");
    }
    return environment;
  }

  @Override
  public List<Environment> environments() {
    return List.copyOf(environments.values());
  }

  @Override
  public Future<ArtifactLock> lock() {
    if (options.isBundle()) {
      return Future.failedFuture(new IllegalStateException("A lock runs in a project folder, and " + options
          .getProjectFolder() + " is a bundle."));
    }
    return validate().compose(_ -> new DownloadLocker(project, registries).lock(findTargets()));
  }

  @Override
  public Vertx getVertx() {
    return vertx;
  }

  @Override
  public OrchestratorOptions getOptions() {
    return options;
  }

  @Override
  public Project getProject() {
    return project;
  }

  @Override
  public ProjectValidator getValidator() {
    return validator;
  }

  @Override
  public Target getMachine() {
    return machine;
  }

  @Override
  public Future<Void> checkFolder(EnvironmentDefinition definition) {
    if (options.isBundle() && definition.mode() == EnvironmentMode.LIVE) {
      return Future.failedFuture(new IllegalStateException("The environment " + definition.name() + " is live, and "
          + "never runs from a bundle."));
    }
    if (!options.isBundle() && definition.mode() == EnvironmentMode.IMMUTABLE) {
      return Future.failedFuture(new IllegalStateException("The environment " + definition.name() + " is immutable, "
          + "and runs only from a bundle, not from the project folder " + options.getProjectFolder() + ". Make one "
          + "with cloudeko build, then apply it."));
    }
    if (!project.getTargets().contains(machine.getLabels())) {
      return Future.failedFuture(new IllegalStateException("The project has no target " + machine + ", the target "
          + "of this machine."));
    }
    return Future.succeededFuture();
  }

  Future<Void> stopWatching() {
    return Future.all(environments.values().stream().map(EnvironmentImpl::stopWatching).toList()).mapEmpty();
  }

  private List<Target> findTargets() {
    return project.getEnvironments()
        .keySet()
        .stream()
        .flatMap(environment -> project.getTargets()
            .stream()
            .map(labels -> new Target().setLabels(labels).addLabel("env", environment)))
        .toList();
  }
}
