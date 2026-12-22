package dev.cloudeko.runtime.supervisor.impl;

import dev.cloudeko.runtime.workload.WorkloadState;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import io.vertx.core.Future;

final class ProcessStatus {

  private final ProcessServiceGrpcClient supervisor;

  ProcessStatus(ProcessServiceGrpcClient supervisor) {
    this.supervisor = supervisor;
  }

  Future<Process> find(String processId) {
    return supervisor.listProcesses(ListProcessesRequest.getDefaultInstance()).map(listed -> listed
        .getProcessesList().stream().filter(found -> found.getId().equals(processId)).findFirst().orElse(null));
  }

  Future<WorkloadStatus> read(String processId, WorkloadStatus attributes) {
    WorkloadStatus known = attributes == null ? new WorkloadStatus() : attributes;
    return find(processId).map(process -> {
      WorkloadState state = state(process, known);
      WorkloadStatus status = new WorkloadStatus().setState(state).setData(known.getData()).setRestarts(0);
      if (process == null) {
        return status;
      }
      return status.setPid(state == WorkloadState.RUNNING ? process.getPid() : null).setExit(process.hasExitCode()
          ? process.getExitCode()
          : null).setRestarts(process.getRestarts());
    });
  }

  private WorkloadState state(Process process, WorkloadStatus known) {
    if (process == null) {
      return WorkloadState.STOPPED;
    }
    return switch (process.getState()) {
      case PROCESS_STATE_RUNNING -> WorkloadState.RUNNING;
      case PROCESS_STATE_EXITED -> known.getPid() != null ? WorkloadState.STARTING
          : process.getExitCode() == 0 ? WorkloadState.SUCCEEDED : WorkloadState.FAILED;
      case PROCESS_STATE_LOST -> WorkloadState.FAILED;
      default -> WorkloadState.STOPPED;
    };
  }
}
