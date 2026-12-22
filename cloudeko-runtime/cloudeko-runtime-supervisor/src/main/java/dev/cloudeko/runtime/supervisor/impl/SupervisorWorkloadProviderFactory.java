package dev.cloudeko.runtime.supervisor.impl;

import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;

public final class SupervisorWorkloadProviderFactory
    implements ProviderFactory<Workload, WorkloadSpecification, WorkloadStatus> {

  @Override
  public WorkloadType getType() {
    return new WorkloadType();
  }

  @Override
  public SupervisorWorkloadProvider create(Vertx vertx, ProviderOptions options) {
    return new SupervisorWorkloadProvider(vertx, GrpcClient.client(vertx), SocketAddress.domainSocketAddress(options
        .getSupervisorSocket()), options.getProjectFolder(), options.getEnvironmentFolder(), options.getRuntimeFolder(),
        options.getApplication(), options.getEnvironment());
  }
}
