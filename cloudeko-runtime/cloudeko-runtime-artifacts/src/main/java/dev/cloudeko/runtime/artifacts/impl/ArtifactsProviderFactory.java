package dev.cloudeko.runtime.artifacts.impl;

import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.ArtifactStatus;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;

public final class ArtifactsProviderFactory implements ProviderFactory<Artifact, ArtifactSpecification, ArtifactStatus> {

  @Override
  public ArtifactType getType() {
    return new ArtifactType();
  }

  @Override
  public ArtifactsProvider create(Vertx vertx, ProviderOptions options) {
    return new ArtifactsProvider(ArtifactServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress
        .domainSocketAddress(options.getArtifactsSocket())), vertx, options);
  }
}
