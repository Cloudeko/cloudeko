package dev.cloudeko.server.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import io.vertx.core.Handler;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.GrpcServerResponse;
import io.vertx.grpc.server.StatusException;

abstract class OrchestratorHandler<Request, Response> implements Handler<GrpcServerRequest<Request, Response>> {

  protected void checkName(String field, String value) {
    if (value.isEmpty()) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field + "' must not be empty.");
    }
  }

  protected Environment findEnvironment(Application application, String name) {
    checkName("environment", name);
    try {
      return application.environment(name);
    } catch (IllegalArgumentException e) {
      throw new StatusException(GrpcStatus.NOT_FOUND, e.getMessage());
    }
  }

  protected void fail(GrpcServerResponse<?, ?> response, Throwable failure) {
    response.fail(switch (failure) {
      case StatusException status -> status;
      case IllegalArgumentException missing -> new StatusException(GrpcStatus.NOT_FOUND, missing.getMessage());
      case IllegalStateException precondition -> new StatusException(GrpcStatus.FAILED_PRECONDITION, precondition
          .getMessage());
      case ProjectException project -> new StatusException(GrpcStatus.FAILED_PRECONDITION, project.getMessage());
      default -> new StatusException(GrpcStatus.UNAVAILABLE, failure.getMessage());
    });
  }
}
