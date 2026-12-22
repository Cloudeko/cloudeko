package dev.cloudeko.runtime.supervisor.impl;

import com.google.protobuf.Duration;
import dev.cloudeko.common.SocketPathLimit;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.CommandPath;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.LoggingRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.WorkloadProvider;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.LogStream;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import dev.cloudeko.supervisor.api.v1.RemoveProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import dev.cloudeko.supervisor.api.v1.TailLogsRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.net.SocketAddress;
import io.vertx.core.streams.ReadStream;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;

public final class SupervisorWorkloadProvider implements WorkloadProvider<WorkloadSpecification, WorkloadStatus> {

  private final WorkloadType type = new WorkloadType();
  private final GrpcClient client;
  private final SocketAddress socket;
  private final ProcessServiceGrpcClient supervisor;
  private final ProcessLauncher launcher;
  private final ProcessStatus processStatus;
  private final ReadyCheck readyCheck;
  private final WorkloadFolder workloadFolder;
  private final DurationParser durationParser = new DurationParser();
  private final SocketPathLimit socketPathLimit = SocketPathLimit.create();
  private final String application;
  private final String environment;

  SupervisorWorkloadProvider(Vertx vertx, GrpcClient client, SocketAddress socket, String projectFolder,
      String environmentFolder, String runtimeFolder, String application, String environment) {
    this.client = client;
    this.socket = socket;
    this.supervisor = ProcessServiceGrpcClient.create(client, socket);
    this.processStatus = new ProcessStatus(supervisor);
    this.readyCheck = new ReadyCheck(vertx, supervisor, processStatus, durationParser);
    this.workloadFolder = new WorkloadFolder(vertx, projectFolder, environmentFolder, runtimeFolder + "/"
        + environment);
    this.launcher = new ProcessLauncher(supervisor, readyCheck, new CommandPath(vertx), workloadFolder, environment);
    this.application = application;
    this.environment = environment;
  }

  @Override
  public WorkloadType getType() {
    return type;
  }

  @Override
  public Future<PlanResponse<WorkloadStatus>> plan(PlanRequest<WorkloadSpecification, WorkloadStatus> request) {
    WorkloadStatus prior = request.getPrior();
    WorkloadSpecification keys = request.getSpecification();
    WorkloadStatus attributes = new WorkloadStatus().setData(workloadFolder.data(request.getAddress())).setRuntime(
        workloadFolder.runtime(request.getAddress()));
    boolean isChanged = prior == null || !request.getChangedKeys().isEmpty();
    ChangeAction action = prior == null ? ChangeAction.CREATE : isChanged ? ChangeAction.REPLACE : null;
    PlanResponse<WorkloadStatus> response = new PlanResponse<WorkloadStatus>().setAction(action).setStatus(isChanged
        ? attributes
        : prior);
    return checkReadySocket(request.getAddress(), keys).map(response);
  }

  @Override
  public Future<ApplyResponse<WorkloadStatus>> apply(ApplyRequest<WorkloadSpecification, WorkloadStatus> request) {
    ResourceAddress address = request.getAddress();
    return checkReadySocket(address, request.getSpecification())
        .compose(_ -> workloadFolder.create(address))
        .compose(_ -> launcher.start(address, processId(address), request.getSpecification()))
        .map(started -> new ApplyResponse<WorkloadStatus>().setStatus(started));
  }

  @Override
  public Future<ReadResponse<WorkloadStatus>> read(ReadRequest<WorkloadStatus> request) {
    WorkloadStatus prior = request.getPrior();
    return processStatus.find(processId(request.getAddress())).map(process -> new ReadResponse<WorkloadStatus>().setStatus(
        process == null ? null : current(process, prior)));
  }

  @Override
  public Future<Void> delete(DeleteRequest<WorkloadStatus> request) {
    String processId = processId(request.getAddress());
    java.time.Duration timeout = durationParser.parse(request.getPrior().getStop());
    StopProcessRequest stop = StopProcessRequest.newBuilder()
        .setId(processId)
        .setTimeout(Duration.newBuilder().setSeconds(timeout.toSeconds()).setNanos(timeout.toNanosPart()))
        .build();
    return supervisor.stopProcess(stop)
        .<Void> mapEmpty()
        .recover(this::ignoreNotFound)
        .compose(_ -> supervisor.removeProcess(RemoveProcessRequest.newBuilder().setId(processId).build()))
        .<Void> mapEmpty()
        .recover(this::ignoreNotFound)
        .compose(_ -> request.isDestroyed() ? workloadFolder.delete(request.getAddress())
            : workloadFolder.deleteRuntime(request.getAddress()));
  }

  @Override
  public Future<WorkloadStatus> status(ResourceAddress address, WorkloadStatus attributes) {
    return processStatus.read(processId(address), attributes);
  }

  @Override
  public Future<ReadStream<LogLine>> logging(LoggingRequest request) {
    ResourceAddress address = request.getAddress();
    if (request.getStreams().isEmpty()) {
      return Future.failedFuture(new IllegalArgumentException("The request for the logs of " + address
          + " names no stream."));
    }
    TailLogsRequest tail = TailLogsRequest.newBuilder()
        .setId(processId(address))
        .addAllStreams(request.getStreams()
            .stream()
            .sorted()
            .map(stream -> stream == dev.cloudeko.runtime.workload.LogStream.STDERR ? LogStream.LOG_STREAM_STDERR
                : LogStream.LOG_STREAM_STDOUT)
            .toList())
        .setLastLines(request.getLastLines())
        .setFollow(request.isFollowed())
        .build();
    return processStatus.find(processId(address))
        .compose(process -> process == null
            ? Future.failedFuture(new IllegalStateException(address + " has no logs, as it has not run."))
            : client.request(socket, ProcessServiceGrpcClient.TailLogs))
        .compose(call -> {
          LogLineStream lines = new LogLineStream(address.getName(), call);
          call.response().onComplete(lines::receive);
          return call.end(tail).<ReadStream<LogLine>> map(lines);
        });
  }

  private WorkloadStatus current(Process process, WorkloadStatus prior) {
    if (prior.getExit() != null) {
      return process.getState() == ProcessState.PROCESS_STATE_EXITED && process.getExitCode() == 0 ? prior : null;
    }
    return switch (process.getState()) {
      case PROCESS_STATE_RUNNING -> new WorkloadStatus(prior.toJson()).setPid(process.getPid());
      case PROCESS_STATE_EXITED -> prior;
      default -> null;
    };
  }

  private Future<Void> checkReadySocket(ResourceAddress address, WorkloadSpecification keys) {
    if (keys.getReady() == null || keys.getReady().getSocket() == null) {
      return Future.succeededFuture();
    }
    try {
      socketPathLimit.check(workloadFolder.socket(address, keys));
      return Future.succeededFuture();
    } catch (IllegalArgumentException e) {
      return Future.failedFuture(new IllegalArgumentException(address + " has a ready socket that cannot be opened. "
          + e.getMessage(), e));
    }
  }

  private Future<Void> ignoreNotFound(Throwable failure) {
    return isNotFound(failure) ? Future.succeededFuture() : Future.failedFuture(failure);
  }

  private boolean isNotFound(Throwable failure) {
    return failure instanceof InvalidStatusException invalid && invalid.actualStatus() == GrpcStatus.NOT_FOUND;
  }

  private String processId(ResourceAddress address) {
    return application + "/" + environment + "/" + address.getName();
  }
}
