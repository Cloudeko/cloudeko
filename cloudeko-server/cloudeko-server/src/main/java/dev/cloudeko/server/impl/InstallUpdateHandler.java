package dev.cloudeko.server.impl;

import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.server.api.v1.InstallUpdateRequest;
import dev.cloudeko.server.api.v1.Operation;
import io.vertx.core.Future;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;
import java.util.Map;

final class InstallUpdateHandler extends OrchestratorHandler<InstallUpdateRequest, Operation> {

  private final Application application;
  private final Map<String, OperationRecorder> operations;

  InstallUpdateHandler(Application application, Map<String, OperationRecorder> operations) {
    this.application = application;
    this.operations = operations;
  }

  @Override
  public void handle(GrpcServerRequest<InstallUpdateRequest, Operation> request) {
    GrpcServerResponse<InstallUpdateRequest, Operation> response = request.response();
    request.handler(install -> {
      checkName("name", install.getName());
      checkName("version", install.getVersion());
      Environment environment = findEnvironment(application, install.getEnvironment());
      OperationRecorder recorder = operations.get(environment.getName());
      environment.plan()
          .install(install.getName(), install.getVersion())
          .update()
          .compose(plan -> Future.succeededFuture(recorder.start(() -> environment.apply(plan))))
          .onSuccess(response::end)
          .onFailure(failure -> fail(response, failure));
    });
  }
}
