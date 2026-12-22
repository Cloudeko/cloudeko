package dev.cloudeko.server.impl;

import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.server.api.v1.GetOperationRequest;
import dev.cloudeko.server.api.v1.Operation;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.StatusException;
import java.util.Map;

final class GetOperationHandler extends OrchestratorHandler<GetOperationRequest, Operation> {

  private final Application application;
  private final Map<String, OperationRecorder> operations;

  GetOperationHandler(Application application, Map<String, OperationRecorder> operations) {
    this.application = application;
    this.operations = operations;
  }

  @Override
  public void handle(GrpcServerRequest<GetOperationRequest, Operation> request) {
    request.handler(get -> {
      Operation operation = operations.get(findEnvironment(application, get.getEnvironment()).getName()).get(get
          .getId());
      if (operation == null) {
        fail(request.response(), new StatusException(GrpcStatus.NOT_FOUND, "The service started no operation '"
            + get.getId() + "' in " + get.getEnvironment() + "."));
        return;
      }
      request.response().end(operation);
    });
  }
}
