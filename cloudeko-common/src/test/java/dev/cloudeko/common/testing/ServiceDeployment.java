package dev.cloudeko.common.testing;

import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import io.vertx.core.Future;

public interface ServiceDeployment {

  Future<Void> start();

  String getSupervisorSocket();

  String getArtifactsSocket();

  String getKmsSocket();

  ProcessServiceGrpcClient getSupervisor();

  ArtifactServiceGrpcClient getArtifacts();

  KeyServiceGrpcClient getKeys();

  Future<Void> close();
}
