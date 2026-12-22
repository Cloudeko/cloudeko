package dev.cloudeko.runtime.kms.impl;

import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.kms.SecretSpecification;
import dev.cloudeko.runtime.kms.SecretStatus;
import dev.cloudeko.runtime.kms.SecretType;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;

public final class SecretsProviderFactory implements ProviderFactory<Secret, SecretSpecification, SecretStatus> {

  @Override
  public SecretType getType() {
    return new SecretType();
  }

  @Override
  public SecretsProvider create(Vertx vertx, ProviderOptions options) {
    KeyServiceGrpcClient keys = KeyServiceGrpcClient.create(GrpcClient.client(vertx), SocketAddress
        .domainSocketAddress(options.getKmsSocket()));
    return new SecretsProvider(new SecretFile(vertx, keys, options.getEnvironmentFolder()), keys);
  }
}
