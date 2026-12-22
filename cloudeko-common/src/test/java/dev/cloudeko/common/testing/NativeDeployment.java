package dev.cloudeko.common.testing;

import dev.cloudeko.artifacts.api.v1.ArtifactServiceGrpcClient;
import dev.cloudeko.kms.api.v1.KeyServiceGrpcClient;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Stream;

public final class NativeDeployment implements ServiceDeployment {

  private static final long WAIT_MILLISECONDS = 30_000;
  private static final long INTERVAL_MILLISECONDS = 100;

  private final Vertx vertx;
  private final ReleaseDownloader binaries;
  private final Path folder;
  private final ProcessServiceGrpcClient supervisor;
  private final ArtifactServiceGrpcClient artifacts;
  private final KeyServiceGrpcClient keys;
  private Process process;

  public NativeDeployment(Path downloads, Map<String, String> versions, Path folder) {
    this.vertx = Vertx.vertx();
    this.binaries = new ReleaseDownloader(vertx, downloads, versions);
    this.folder = folder;
    GrpcClient grpc = GrpcClient.client(vertx);
    this.supervisor = ProcessServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(getSupervisorSocket()));
    this.artifacts = ArtifactServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(getArtifactsSocket()));
    this.keys = KeyServiceGrpcClient.create(grpc, SocketAddress.domainSocketAddress(getKmsSocket()));
  }

  @Override
  public Future<Void> start() {
    String servicesFile = folder.resolve("services.yaml").toString();
    Future<Map<String, String>> downloaded = binaries.download();
    return downloaded.compose(_ -> vertx.fileSystem().mkdirs(folder.toString())).compose(_ -> vertx.fileSystem()
        .writeFile(servicesFile, Buffer.buffer("""
            kms:
              program: '%s'
              arguments: [kms, kms.sock]
            artifacts:
              program: '%s'
              arguments: [artifacts, artifacts.sock]
            """.formatted(downloaded.result().get("kms"), downloaded.result().get("artifacts"))))).compose(_ -> {
          try {
            process = new ProcessBuilder(downloaded.result().get("supervisor"), servicesFile, folder.resolve(
                "supervisor").toString(), getSupervisorSocket()).redirectErrorStream(true).redirectOutput(folder
                    .resolve("supervisor.log").toFile())
                .start();
          } catch (IOException e) {
            return Future.failedFuture(e);
          }
          return awaitSockets(List.of(getSupervisorSocket(), getKmsSocket(), getArtifactsSocket()), 0);
        });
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
    CompletionStage<?> exited = CompletableFuture.completedFuture(null);
    if (process != null) {
      process.destroy();
      exited = process.onExit();
    }
    return Future.fromCompletionStage(exited.thenComposeAsync(_ -> vertx.close().toCompletionStage()).thenRun(
        this::deleteFolder));
  }

  private Future<Void> awaitSockets(List<String> sockets, long waited) {
    if (sockets.isEmpty()) {
      return Future.succeededFuture();
    }
    if (waited > WAIT_MILLISECONDS) {
      return Future.failedFuture(new IllegalStateException(sockets.getFirst() + " did not open within "
          + WAIT_MILLISECONDS + " ms. The output of the supervisor is in " + folder.resolve("supervisor.log") + "."));
    }
    return vertx.fileSystem().exists(sockets.getFirst()).compose(exists -> exists ? awaitSockets(sockets.subList(1,
        sockets.size()), waited)
        : vertx.timer(INTERVAL_MILLISECONDS).compose(_ -> awaitSockets(sockets, waited
            + INTERVAL_MILLISECONDS)));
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
