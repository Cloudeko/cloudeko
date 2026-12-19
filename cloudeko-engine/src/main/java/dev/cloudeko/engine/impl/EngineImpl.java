package dev.cloudeko.engine.impl;

import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.engine.Application;
import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.config.impl.ConfigReaderImpl;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.provider.impl.ProviderRegistryImpl;
import dev.cloudeko.engine.provider.internal.ProviderFactory;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.provider.internal.ServiceClients;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import java.util.LinkedHashMap;
import java.util.Map;

public final class EngineImpl implements Engine {

  private final EngineOptions options;
  private final ProviderFactory providers;
  private ApplicationImpl application;

  public EngineImpl(EngineOptions options, ProviderFactory providers) {
    if (options.getProjectFolder() == null) {
      throw new IllegalArgumentException("The engine options have no projectFolder.");
    }
    if (options.getDataFolder() == null) {
      throw new IllegalArgumentException("The engine options have no dataFolder.");
    }
    if (options.getSupervisorSocket() == null) {
      throw new IllegalArgumentException("The engine options have no supervisorSocket.");
    }
    if (options.getArtifactsSocket() == null) {
      throw new IllegalArgumentException("The engine options have no artifactsSocket.");
    }
    if (options.getKmsSocket() == null) {
      throw new IllegalArgumentException("The engine options have no kmsSocket.");
    }
    this.options = new EngineOptions(options.toJson());
    this.providers = providers;
  }

  @Override
  public Future<?> deploy(Context context) {
    Vertx vertx = context.owner();
    GrpcClient grpc = GrpcClient.client(vertx);
    ServiceClients clients = new ServiceClients(ProcessServiceGrpcClient.create(grpc, SocketAddress
        .domainSocketAddress(options.getSupervisorSocket())), ArtifactServiceGrpcClient.create(grpc,
            SocketAddress
                .domainSocketAddress(options.getArtifactsSocket())),
        KeyServiceGrpcClient.create(grpc, SocketAddress
            .domainSocketAddress(options.getKmsSocket())));
    return new ConfigReaderImpl(vertx.fileSystem()).read(options.getProjectFolder() + "/cloudeko.yaml").compose(
        config -> connect(vertx, clients, config)).compose(created -> created.validate().map(created)).compose(
            validated -> {
              application = validated;
              return Future.succeededFuture();
            });
  }

  @Override
  public Application getApplication() {
    if (application == null) {
      throw new IllegalStateException("The engine is not deployed.");
    }
    return application;
  }

  /**
   * Connects the providers of each environment, and makes the application over them.
   */
  private Future<ApplicationImpl> connect(Vertx vertx, ServiceClients clients, Config config) {
    Map<String, ProviderRegistry> registries = new LinkedHashMap<>();
    config.environments().keySet().forEach(environment -> registries.put(environment, new ProviderRegistryImpl(
        providers.create(vertx, clients, config.name(), environment))));
    return Future.all(registries.values().stream().map(ProviderRegistry::connect).toList()).map(
        _ -> new ApplicationImpl(vertx, options, config, clients, registries));
  }
}
