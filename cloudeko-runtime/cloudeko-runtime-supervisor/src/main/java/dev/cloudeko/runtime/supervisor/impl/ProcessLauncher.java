package dev.cloudeko.runtime.supervisor.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.CommandPath;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.CommandLine;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.RestartPolicy;
import dev.cloudeko.supervisor.api.v1.StartProcessRequest;
import dev.cloudeko.supervisor.api.v1.WaitProcessRequest;
import io.vertx.core.Future;
import java.util.List;

final class ProcessLauncher {

  private final ProcessServiceGrpcClient supervisor;
  private final ReadyCheck readyCheck;
  private final CommandPath commandPath;
  private final WorkloadFolder workloadFolder;
  private final String environment;

  ProcessLauncher(ProcessServiceGrpcClient supervisor, ReadyCheck readyCheck, CommandPath commandPath,
      WorkloadFolder workloadFolder, String environment) {
    this.supervisor = supervisor;
    this.readyCheck = readyCheck;
    this.commandPath = commandPath;
    this.workloadFolder = workloadFolder;
    this.environment = environment;
  }

  Future<WorkloadStatus> start(ResourceAddress address, String processId, WorkloadSpecification keys) {
    List<String> command = keys.getCommand();
    String data = workloadFolder.data(address);
    String folder = workloadFolder.working(address, keys);
    boolean isOnce = keys.getRun().equals("once");
    Future<Process> started = commandPath.find(command.getFirst(), keys.getPath())
        .compose(program -> supervisor.startProcess(StartProcessRequest.newBuilder()
            .setId(processId)
            .setCommandLine(commandLine(program, keys, folder, data))
            .setRestartPolicy(isOnce ? RestartPolicy.RESTART_POLICY_NEVER : RestartPolicy.RESTART_POLICY_ALWAYS)
            .build()))
        .recover(failure -> Future.failedFuture(new IllegalStateException(address + " cannot start: " + failure
            .getMessage(), failure)));
    WorkloadStatus attributes = new WorkloadStatus().setData(data).setRuntime(workloadFolder.runtime(address))
        .setStop(keys.getStop() == null ? "10s"
            : keys.getStop());
    return isOnce ? exited(address, processId, started, attributes)
        : started.compose(_ -> readyCheck.await(address, processId, keys.getReady(), folder))
            .map(_ -> attributes.setPid(started.result().getPid()));
  }

  private CommandLine.Builder commandLine(String program, WorkloadSpecification keys, String folder,
      String data) {
    List<String> command = keys.getCommand();
    return CommandLine.newBuilder()
        .setProgram(program)
        .addAllArguments(command.subList(1, command.size()))
        .setWorkingFolder(folder)
        .putEnvironment("DATA_DIR", data)
        .putEnvironment("CLOUDEKO_ENVIRONMENT", environment)
        .putEnvironment("PATH", commandPath.getVariable(keys.getPath()))
        .putAllEnvironment(keys.getEnv());
  }

  private Future<WorkloadStatus> exited(ResourceAddress address, String processId, Future<Process> started,
      WorkloadStatus attributes) {
    return started.compose(_ -> supervisor.waitProcess(WaitProcessRequest.newBuilder().setId(processId).build()))
        .compose(process -> process.hasExitCode() && process.getExitCode() == 0 ? Future.succeededFuture(attributes
            .setExit(0))
            : Future.failedFuture(new IllegalStateException(address + (process.hasExitCode()
                ? " exited with code " + process.getExitCode() + "."
                : " stopped before it exited."))));
  }
}
