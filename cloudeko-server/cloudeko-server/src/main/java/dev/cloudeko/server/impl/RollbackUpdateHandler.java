package dev.cloudeko.server.impl;

import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.server.api.v1.Operation;
import dev.cloudeko.server.api.v1.RollbackUpdateRequest;
import io.vertx.core.Future;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;
import java.util.Map;

final class RollbackUpdateHandler extends OrchestratorHandler<RollbackUpdateRequest, Operation> {

  private final Application application;
  private final Map<String, OperationRecorder> operations;

  RollbackUpdateHandler(Application application, Map<String, OperationRecorder> operations) {
    this.application = application;
    this.operations = operations;
  }

  @Override
  public void handle(GrpcServerRequest<RollbackUpdateRequest, Operation> request) {
    GrpcServerResponse<RollbackUpdateRequest, Operation> response = request.response();
    request.handler(rollback -> {
      checkName("name", rollback.getName());
      Environment environment = findEnvironment(application, rollback.getEnvironment());
      OperationRecorder recorder = operations.get(environment.getName());
      environment.plan()
          .rollback(rollback.getName())
          .update()
          .compose(plan -> Future.succeededFuture(recorder.start(() -> environment.apply(plan))))
          .onSuccess(response::end)
          .onFailure(failure -> fail(response, failure));
    });
  }
}
