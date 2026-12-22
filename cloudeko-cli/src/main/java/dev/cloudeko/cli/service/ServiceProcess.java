package dev.cloudeko.cli.service;

import dev.cloudeko.server.api.v1.ListUpdatesRequest;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.CommandLine;
import dev.cloudeko.supervisor.api.v1.LogStream;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.RemoveProcessRequest;
import dev.cloudeko.supervisor.api.v1.RestartPolicy;
import dev.cloudeko.supervisor.api.v1.StartProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import java.nio.file.Path;
import java.util.List;

final class ServiceProcess {

  private static final long WAIT_MILLISECONDS = 30_000;
  private static final long POLL_MILLISECONDS = 100;

  private final Vertx vertx;
  private final ProcessServiceGrpcClient supervisor;
  private final OrchestratorServiceGrpcClient service;
  private final String socket;

  ServiceProcess(Vertx vertx, String supervisorSocket, String socket) {
    this.vertx = vertx;
    GrpcClient client = GrpcClient.client(vertx);
    this.supervisor = ProcessServiceGrpcClient.create(client, SocketAddress.domainSocketAddress(supervisorSocket));
    this.service = OrchestratorServiceGrpcClient.create(client, SocketAddress.domainSocketAddress(socket));
    this.socket = socket;
  }

  Future<Void> start(String id, String distribution, List<String> arguments) {
    boolean isWindows = System.getProperty("os.name").startsWith("Windows");
    String program = Path.of(distribution, "bin", isWindows ? "cloudeko.exe" : "cloudeko").toAbsolutePath()
        .toString();
    StartProcessRequest start = StartProcessRequest.newBuilder()
        .setId(id)
        .setCommandLine(CommandLine.newBuilder()
            .setProgram(program)
            .addAllArguments(arguments)
            .setWorkingFolder(Path.of(distribution).toAbsolutePath().toString()))
        .setRestartPolicy(RestartPolicy.RESTART_POLICY_ALWAYS)
        .addLoggedStreams(LogStream.LOG_STREAM_STDERR)
        .build();
    return supervisor.stopProcess(StopProcessRequest.newBuilder()
        .setId(id)
        .setTimeout(com.google.protobuf.Duration.newBuilder().setSeconds(10))
        .build())
        .compose(_ -> supervisor.removeProcess(RemoveProcessRequest.newBuilder().setId(id).build()))
        .mapEmpty()
        .recover(failure -> isNotFound(failure) ? Future.succeededFuture() : Future.failedFuture(failure))
        .compose(_ -> supervisor.startProcess(start))
        .compose(_ -> awaitAnswer(System.currentTimeMillis() + WAIT_MILLISECONDS));
  }

  private Future<Void> awaitAnswer(long deadline) {
    return service.listUpdates(ListUpdatesRequest.getDefaultInstance())
        .<Void> mapEmpty()
        .recover(failure -> failure instanceof InvalidStatusException ? Future.succeededFuture() : retry(deadline));
  }

  private Future<Void> retry(long deadline) {
    if (System.currentTimeMillis() > deadline) {
      return Future.failedFuture(new IllegalStateException(socket + " did not respond within " + WAIT_MILLISECONDS
          / 1000 + " s. Its output is in supervisor.log in the data folder."));
    }
    return vertx.timer(POLL_MILLISECONDS).compose(_ -> awaitAnswer(deadline));
  }

  private boolean isNotFound(Throwable failure) {
    return failure instanceof InvalidStatusException status && status.actualStatus() == GrpcStatus.NOT_FOUND;
  }
}
