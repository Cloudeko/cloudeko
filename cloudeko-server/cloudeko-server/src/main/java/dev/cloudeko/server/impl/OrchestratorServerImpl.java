package dev.cloudeko.server.impl;

import dev.cloudeko.common.SocketPathLimit;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.server.OrchestratorServer;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.file.FileSystem;
import io.vertx.core.http.HttpServer;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.server.GrpcServer;
import java.net.SocketException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class OrchestratorServerImpl implements OrchestratorServer {

  private static final System.Logger LOGGER = System.getLogger(OrchestratorServerImpl.class.getName());

  private final Application application;
  private final String socket;
  private HttpServer httpServer;

  public OrchestratorServerImpl(Application application, String socket) {
    this.application = application;
    this.socket = socket;
  }

  @Override
  public Future<?> deploy(Context context) {
    try {
      SocketPathLimit.create().check(socket);
    } catch (IllegalArgumentException e) {
      return Future.failedFuture(e);
    }
    Map<String, OperationRecorder> operations = new LinkedHashMap<>();
    for (Environment environment : application.environments()) {
      OperationRecorder recorder = new OperationRecorder();
      environment.progressHandler(recorder);
      operations.put(environment.getName(), recorder);
    }
    GrpcServer grpcServer = GrpcServer.server(context.owner()).addService(new OrchestratorGrpcService(application,
        operations));
    httpServer = context.owner().createHttpServer().requestHandler(grpcServer);
    FileSystem fileSystem = context.owner().fileSystem();
    return fileSystem.exists(socket)
        .compose(hasFile -> hasFile ? fileSystem.delete(socket) : Future.succeededFuture())
        .compose(_ -> httpServer.listen(SocketAddress.domainSocketAddress(socket)))
        .recover(failure -> Future.failedFuture(new SocketException("Socket '" + socket + "' cannot be opened: "
            + failure.getMessage())))
        .compose(_ -> {
          LOGGER.log(System.Logger.Level.INFO, "The orchestrator of {0} listens on ''{1}''.", application.getName(),
              socket);
          return Future.succeededFuture();
        });
  }

  @Override
  public Future<?> undeploy(Context context) {
    return httpServer == null ? Future.succeededFuture() : httpServer.close();
  }
}
