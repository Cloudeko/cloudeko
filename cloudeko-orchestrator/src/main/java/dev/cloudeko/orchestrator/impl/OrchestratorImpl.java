package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.common.SocketPathLimit;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Orchestrator;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.ProviderRegistryImpl;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OrchestratorImpl implements Orchestrator {

  private final OrchestratorOptions options;
  private final Project project;
  private final List<ProviderFactory<?, ?, ?>> factories;
  private ApplicationImpl application;

  public OrchestratorImpl(OrchestratorOptions options, Project project, List<ProviderFactory<?, ?, ?>> factories) {
    if (project == null) {
      throw new IllegalArgumentException("The orchestrator has no project.");
    }
    if (options.getProjectFolder() == null) {
      throw new IllegalArgumentException("The orchestrator options have no projectFolder.");
    }
    if (options.getDataFolder() == null) {
      throw new IllegalArgumentException("The orchestrator options have no dataFolder.");
    }
    if (options.getRuntimeFolder() == null) {
      throw new IllegalArgumentException("The orchestrator options have no runtimeFolder.");
    }
    if (options.getSupervisorSocket() == null) {
      throw new IllegalArgumentException("The orchestrator options have no supervisorSocket.");
    }
    if (options.getArtifactsSocket() == null) {
      throw new IllegalArgumentException("The orchestrator options have no artifactsSocket.");
    }
    if (options.getKmsSocket() == null) {
      throw new IllegalArgumentException("The orchestrator options have no kmsSocket.");
    }
    SocketPathLimit limit = SocketPathLimit.create();
    limit.check(options.getSupervisorSocket());
    limit.check(options.getArtifactsSocket());
    limit.check(options.getKmsSocket());
    this.options = new OrchestratorOptions(options.toJson());
    this.project = project;
    this.factories = factories;
  }

  @Override
  public Future<?> deploy(Context context) {
    if (project.getName() == null || project.getVersion() == null) {
      return Future.failedFuture(new IllegalArgumentException("The project has no " + (project.getName() == null
          ? "name."
          : "version.")));
    }
    if (project.getEnvironments().isEmpty()) {
      return Future.failedFuture(new IllegalArgumentException("The project has no environment."));
    }
    Vertx vertx = context.owner();
    Map<String, ProviderRegistry> registries = new LinkedHashMap<>();
    project.getEnvironments().keySet().forEach(environment -> registries.put(environment, connect(vertx, environment)));
    Future<ApplicationImpl> created = Future.all(registries.values().stream().map(ProviderRegistry::connect).toList())
        .map(_ -> new ApplicationImpl(vertx, options, project, registries));
    return created.compose(ApplicationImpl::validate).compose(_ -> publish(created.result()));
  }

  @Override
  public Future<?> undeploy(Context context) {
    return application == null ? Future.succeededFuture() : application.stopWatching();
  }

  @Override
  public Application getApplication() {
    if (application == null) {
      throw new IllegalStateException("The orchestrator is not deployed.");
    }
    return application;
  }

  private ProviderRegistry connect(Vertx vertx, String environment) {
    ProviderOptions providerOptions = new ProviderOptions()
        .setApplication(project.getName())
        .setEnvironment(environment)
        .setProjectFolder(options.getProjectFolder())
        .setDataFolder(options.getDataFolder())
        .setEnvironmentFolder(options.getDataFolder() + "/environments/" + environment)
        .setRuntimeFolder(options.getRuntimeFolder())
        .setSupervisorSocket(options.getSupervisorSocket())
        .setArtifactsSocket(options.getArtifactsSocket())
        .setKmsSocket(options.getKmsSocket())
        .setBundle(options.isBundle())
        .setArtifactLock(project.getArtifactLock());
    List<Provider<?, ?, ?>> providers = factories.stream()
        .<Provider<?, ?, ?>> map(factory -> factory.create(vertx, providerOptions))
        .toList();
    return new ProviderRegistryImpl(providers);
  }

  private Future<Void> publish(ApplicationImpl created) {
    application = created;
    return Future.succeededFuture();
  }
}
