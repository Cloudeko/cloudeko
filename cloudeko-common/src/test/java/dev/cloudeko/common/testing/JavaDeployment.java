package dev.cloudeko.common.testing;

import dev.cloudeko.artifacts.ArtifactServer;
import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.kms.KeyManagementService;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
import dev.cloudeko.supervisor.Supervisor;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public final class JavaDeployment implements ServiceDeployment {

  private final Vertx vertx;
  private final Path folder;
  private final ProcessServiceGrpcClient supervisor;
  private final ArtifactServiceGrpcClient artifacts;
  private final KeyServiceGrpcClient keys;
  private Future<List<String>> deployments;

  public JavaDeployment(Path folder) {
    this.vertx = Vertx.vertx();
    this.folder = folder;
    GrpcClient grpc = GrpcClient.client(vertx);
    this.supervisor = ProcessServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(getSupervisorSocket()));
    this.artifacts = ArtifactServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(getArtifactsSocket()));
    this.keys = KeyServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(getKmsSocket()));
  }

  @Override
  public Future<Void> start() {
    Path servicesFile = folder.resolve("services.yaml");
    deployments = vertx.fileSystem().mkdirs(folder.toString()).compose(_ -> vertx.fileSystem().writeFile(servicesFile
        .toString(), Buffer.buffer("{}\n"))).compose(_ -> Future.all(vertx.deployVerticle(
            Supervisor.create(
                servicesFile, folder.resolve("supervisor"), Path.of(getSupervisorSocket()))),
            vertx.deployVerticle(
                ArtifactServer.create(folder.resolve("artifacts"), Path.of(getArtifactsSocket()), Map.of())),
            vertx
                .deployVerticle(KeyManagementService.create(folder.resolve("kms"), Path.of(getKmsSocket())))))
        .map(deployed -> deployed.<String> list());
    return deployments.mapEmpty();
  }

  @Override
  public String getSupervisorSocket() {
    return folder.resolve("supervisor.sock").toString();
  }

  @Override
  public String getArtifactsSocket() {
    return folder.resolve("artifacts.sock").toString();
  }

  @Override
  public String getKmsSocket() {
    return folder.resolve("kms.sock").toString();
  }

  @Override
  public ProcessServiceGrpcClient getSupervisor() {
    return supervisor;
  }

  @Override
  public ArtifactServiceGrpcClient getArtifacts() {
    return artifacts;
  }

  @Override
  public KeyServiceGrpcClient getKeys() {
    return keys;
  }

  @Override
  public Future<Void> close() {
    return Future.fromCompletionStage(deployments.otherwise(List.of()).toCompletionStage().thenComposeAsync(_ -> vertx.close()
        .toCompletionStage()).thenRun(this::deleteFolder));
  }

  private void deleteFolder() {
    try (Stream<Path> walked = Files.walk(folder)) {
      List<Path> paths = walked.toList();
      paths.forEach(path -> path.toFile().setWritable(true));
      for (Path path : paths.reversed()) {
        Files.delete(path);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
