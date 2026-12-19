package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.ProviderFactory;
import dev.cloudeko.engine.provider.internal.ServiceClients;
import io.vertx.core.Vertx;
import java.util.List;

/**
 * The providers of the five sections, over the services that the engine options name.
 */
public final class ServiceProviders implements ProviderFactory {

  private final String projectFolder;
  private final String dataFolder;

  public ServiceProviders(EngineOptions options) {
    this.projectFolder = options.getProjectFolder();
    this.dataFolder = options.getDataFolder();
  }

  @Override
  public List<Provider> create(Vertx vertx, ServiceClients clients, String application, String environment) {
    return List.of(new ArtifactsProvider(clients.artifacts(), vertx.fileSystem(), projectFolder, application),
        new BuildsProvider(vertx, projectFolder, dataFolder), new FilesProvider(vertx.fileSystem(), dataFolder),
        new SecretsProvider(new SecretFile(vertx.fileSystem(), clients.keys(), dataFolder)), new WorkloadsProvider(
            vertx, clients.supervisor(), projectFolder, dataFolder, application, environment));
  }
}
