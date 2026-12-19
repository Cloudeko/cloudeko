package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.LogLine;
import dev.cloudeko.engine.LogOptions;
import dev.cloudeko.engine.Workload;
import dev.cloudeko.engine.WorkloadState;
import dev.cloudeko.engine.WorkloadStatus;
import dev.cloudeko.engine.store.internal.ResourceState;
import dev.cloudeko.engine.store.internal.State;
import dev.cloudeko.engine.store.internal.StateStore;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.ListProcessesResponse;
import dev.cloudeko.supervisor.api.v1.LogStream;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.TailLogsRequest;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.core.streams.ReadStream;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import java.util.LinkedHashMap;
import java.util.Map;

final class WorkloadImpl implements Workload {

  private final String name;
  private final ProcessServiceGrpcClient supervisor;
  private final StateStore store;
  private final String processId;

  WorkloadImpl(String name, ProcessServiceGrpcClient supervisor, StateStore store, String application) {
    this.name = name;
    this.supervisor = supervisor;
    this.store = store;
    this.processId = application + "/" + name;
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public Future<WorkloadStatus> status() {
    Future<State> state = store.read();
    Future<ListProcessesResponse> listed = supervisor.listProcesses(ListProcessesRequest.getDefaultInstance());
    return Future.all(state, listed).map(_ -> {
      ResourceState resource = state.result().resourcesByAddress().get("workloads." + name);
      JsonObject attributes = resource == null ? new JsonObject() : resource.attributes();
      Map<String, Integer> ports = new LinkedHashMap<>();
      attributes.getJsonObject("ports", new JsonObject()).forEach(port -> ports.put(port.getKey(), ((Number) port
          .getValue()).intValue()));
      Process process = listed.result().getProcessesList().stream().filter(found -> found.getId().equals(processId))
          .findFirst().orElse(null);
      WorkloadState workloadState = switch (process == null ? null : process.getState()) {
        case PROCESS_STATE_RUNNING -> WorkloadState.RUNNING;
        case PROCESS_STATE_EXITED -> attributes.containsKey("pid") ? WorkloadState.STARTING
            : process
                .getExitCode() == 0 ? WorkloadState.SUCCEEDED : WorkloadState.FAILED;
        case PROCESS_STATE_LOST -> WorkloadState.FAILED;
        case null, default -> WorkloadState.STOPPED;
      };
      return new WorkloadStatus().setState(workloadState).setUrl(attributes.getString("url")).setPorts(ports).setPid(
          workloadState == WorkloadState.RUNNING ? process.getPid() : null).setExitCode(
              process != null && process
                  .hasExitCode() ? process.getExitCode() : null)
          .setRestarts(process == null ? 0 : process.getRestarts());
    });
  }

  @Override
  public Future<ReadStream<LogLine>> logs(LogOptions options) {
    TailLogsRequest request = TailLogsRequest.newBuilder().setId(processId).addStreams(LogStream.LOG_STREAM_STDOUT)
        .addStreams(LogStream.LOG_STREAM_STDERR).setLastLines(options.getLines()).setFollow(options.isFollow())
        .build();
    return supervisor.tailLogs(request).<ReadStream<LogLine>> map(responses -> new LogLineStream(name, responses))
        .recover(failure -> Future.failedFuture(failure instanceof InvalidStatusException invalid && invalid
            .actualStatus() == GrpcStatus.NOT_FOUND ? new IllegalStateException("workloads." + name
                + " has no logs, as it has not run.") : failure));
  }
}
