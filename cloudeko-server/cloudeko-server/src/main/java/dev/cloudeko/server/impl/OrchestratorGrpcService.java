package dev.cloudeko.server.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.server.api.v1.OrchestratorServiceGrpcService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import io.vertx.grpc.transcoding.TranscodingServiceMethod;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class OrchestratorGrpcService implements Service {

  private final Application application;
  private final Map<String, OperationRecorder> operations;

  OrchestratorGrpcService(Application application, Map<String, OperationRecorder> operations) {
    this.application = application;
    this.operations = operations;
  }

  @Override
  public ServiceName name() {
    return OrchestratorServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return OrchestratorServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    List<ServiceMethod<?, ?>> methods = new ArrayList<>(OrchestratorServiceGrpcService.all());
    methods.sort(Comparator.comparing(method -> !(method instanceof TranscodingServiceMethod<?, ?> transcodingMethod
        && transcodingMethod.options().getPath().contains(":"))));
    return methods;
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "ListUpdates" -> new ListUpdatesHandler(application);
      case "PlanUpdate" -> new PlanUpdateHandler(application);
      case "InstallUpdate" -> new InstallUpdateHandler(application, operations);
      case "RollbackUpdate" -> new RollbackUpdateHandler(application, operations);
      case "GetOperation" -> new GetOperationHandler(application, operations);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
