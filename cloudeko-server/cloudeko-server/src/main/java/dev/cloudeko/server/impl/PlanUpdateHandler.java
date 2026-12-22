package dev.cloudeko.server.impl;

import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.server.api.v1.PlanUpdateRequest;
import dev.cloudeko.server.api.v1.PlanUpdateResponse;
import dev.cloudeko.server.api.v1.ResourceChange;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;

final class PlanUpdateHandler extends OrchestratorHandler<PlanUpdateRequest, PlanUpdateResponse> {

  private final Application application;

  PlanUpdateHandler(Application application) {
    this.application = application;
  }

  @Override
  public void handle(GrpcServerRequest<PlanUpdateRequest, PlanUpdateResponse> request) {
    GrpcServerResponse<PlanUpdateRequest, PlanUpdateResponse> response = request.response();
    request.handler(update -> {
      checkName("name", update.getName());
      checkName("version", update.getVersion());
      findEnvironment(application, update.getEnvironment()).plan()
          .install(update.getName(), update.getVersion())
          .update()
          .map(plan -> PlanUpdateResponse.newBuilder()
              .addAllChanges(plan.getChanges().stream().map(change -> ResourceChange.newBuilder()
                  .setAction(change.getAction().name().toLowerCase())
                  .setAddress(change.getAddress().toString())
                  .addAllReasons(change.getReasons())
                  .build()).toList())
              .build())
          .onSuccess(response::end)
          .onFailure(failure -> fail(response, failure));
    });
  }
}
