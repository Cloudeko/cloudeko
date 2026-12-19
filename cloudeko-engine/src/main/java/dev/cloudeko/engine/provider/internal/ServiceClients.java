package dev.cloudeko.engine.provider.internal;

import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;

/**
 * The clients of the services that the providers work through, each on the socket that the engine options name.
 */
public record ServiceClients(ProcessServiceGrpcClient supervisor, ArtifactServiceGrpcClient artifacts,
    KeyServiceGrpcClient keys) {
}
