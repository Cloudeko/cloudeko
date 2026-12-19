package dev.cloudeko.engine.provider.impl;

import com.google.protobuf.Duration;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import dev.cloudeko.supervisor.api.v1.CommandLine;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import dev.cloudeko.supervisor.api.v1.RemoveProcessRequest;
import dev.cloudeko.supervisor.api.v1.RestartPolicy;
import dev.cloudeko.supervisor.api.v1.StartProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import dev.cloudeko.supervisor.api.v1.WaitProcessRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.NetServer;
import io.vertx.core.net.NetSocket;
import io.vertx.grpc.client.InvalidStatusException;
import io.vertx.grpc.common.GrpcStatus;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Runs each workload as the process {@code <APPLICATION>/<NAME>} of {@code cloudeko-supervisor}, with its writable
 * folder in {@code workloads/<NAME>} of the data folder. A port without a number gets a free one at its first apply,
 * and keeps it while the state has it.
 */
public final class WorkloadsProvider implements Provider {

  private final Vertx vertx;
  private final ProcessServiceGrpcClient supervisor;
  private final ReadyCheck readyCheck;
  private final String projectFolder;
  private final String dataFolder;
  private final String application;
  private final String environment;

  public WorkloadsProvider(Vertx vertx, ProcessServiceGrpcClient supervisor, String projectFolder, String dataFolder,
      String application, String environment) {
    this.vertx = vertx;
    this.supervisor = supervisor;
    this.readyCheck = new ReadyCheck(vertx, supervisor);
    this.projectFolder = projectFolder;
    this.dataFolder = dataFolder;
    this.application = application;
    this.environment = environment;
  }

  @Override
  public Future<TypeSchema> getSchema() {
    return Future.succeededFuture(new SchemaFile("workloads").read());
  }

  @Override
  public Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys) {
    JsonObject attributes = new JsonObject().put("data", dataFolder + "/workloads/" + address.substring(
        "workloads.".length()));
    JsonObject ports = new JsonObject();
    JsonArray named = keys.getJsonArray("ports", new JsonArray());
    for (Object port : named) {
      if (port instanceof JsonObject fixed) {
        ports.put(fixed.getString("name"), fixed.getInteger("port"));
      } else if (prior != null && prior.getJsonObject("ports", new JsonObject()).containsKey((String) port)) {
        ports.put((String) port, prior.getJsonObject("ports").getInteger((String) port));
      }
    }
    if (!ports.isEmpty() && ports.size() == named.size()) {
      attributes.put("ports", ports).put("url", "http://127.0.0.1:" + ports.getInteger(ports.fieldNames().iterator()
          .next()));
    }
    if (prior == null) {
      return Future.succeededFuture(new PlannedChange(ChangeAction.CREATE, attributes));
    }
    return Future.succeededFuture(changedKeys.isEmpty() ? new PlannedChange(null, prior)
        : new PlannedChange(ChangeAction.REPLACE, attributes));
  }

  @Override
  public Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys) {
    String data = dataFolder + "/workloads/" + address.substring("workloads.".length());
    JsonArray named = keys.getJsonArray("ports", new JsonArray());
    JsonObject priorPorts = prior == null ? new JsonObject() : prior.getJsonObject("ports", new JsonObject());
    List<String> free = named.stream().filter(port -> port instanceof String name && !priorPorts.containsKey(name))
        .map(String.class::cast).toList();
    return vertx.fileSystem().mkdirs(data).compose(_ -> allocate(free.size())).compose(allocated -> {
      JsonObject ports = new JsonObject();
      for (Object port : named) {
        if (port instanceof JsonObject fixed) {
          ports.put(fixed.getString("name"), fixed.getInteger("port"));
        } else {
          ports.put((String) port, free.contains(port) ? allocated.get(free.indexOf(port))
              : priorPorts.getInteger(
                  (String) port));
        }
      }
      return start(address, keys, data, ports);
    });
  }

  @Override
  public Future<JsonObject> read(String address, JsonObject prior) {
    String processId = application + "/" + address.substring("workloads.".length());
    return supervisor.listProcesses(ListProcessesRequest.getDefaultInstance()).map(listed -> {
      Process process = listed.getProcessesList().stream().filter(found -> found.getId().equals(processId))
          .findFirst().orElse(null);
      if (process == null) {
        return null;
      }
      if (prior.containsKey("exit")) {
        return process.getState() == ProcessState.PROCESS_STATE_EXITED && process.getExitCode() == 0 ? prior : null;
      }
      return switch (process.getState()) {
        case PROCESS_STATE_RUNNING -> prior.copy().put("pid", process.getPid());
        case PROCESS_STATE_EXITED -> prior;
        default -> null;
      };
    });
  }

  @Override
  public Future<Void> delete(String address, JsonObject prior) {
    String processId = application + "/" + address.substring("workloads.".length());
    String stop = prior.getString("stop");
    long milliseconds = Long.parseLong(stop.replaceAll("[a-z]+$", "")) * (stop.endsWith("ms") ? 1
        : stop.endsWith("m") ? 60_000 : 1_000);
    StopProcessRequest request = StopProcessRequest.newBuilder().setId(processId).setTimeout(Duration.newBuilder()
        .setSeconds(milliseconds / 1000).setNanos((int) (milliseconds % 1000) * 1_000_000)).build();
    return supervisor.stopProcess(request).<Void> mapEmpty()
        .recover(failure -> failure instanceof InvalidStatusException invalid
            && invalid.actualStatus() == GrpcStatus.NOT_FOUND ? Future.succeededFuture() : Future.failedFuture(failure))
        .compose(_ -> supervisor.removeProcess(RemoveProcessRequest.newBuilder().setId(processId).build()))
        .<Void> mapEmpty().recover(failure -> failure instanceof InvalidStatusException invalid && invalid
            .actualStatus() == GrpcStatus.NOT_FOUND ? Future.succeededFuture() : Future.failedFuture(failure));
  }

  /**
   * Finds free ports: it listens on port 0 once for each, and closes them again.
   */
  private Future<List<Integer>> allocate(int count) {
    List<Future<NetServer>> servers = IntStream.range(0, count).mapToObj(_ -> vertx.createNetServer().connectHandler(
        NetSocket::close).listen(0,
            "127.0.0.1"))
        .toList();
    return Future.all(servers).compose(_ -> Future.all(servers.stream().map(server -> server.result().close())
        .toList())).map(_ -> servers.stream().map(server -> server.result().actualPort()).toList());
  }

  /**
   * Starts the process of a workload, and waits until it is ready, or until it exited when it runs once.
   */
  private Future<JsonObject> start(String address, JsonObject keys, String data, JsonObject ports) {
    String processId = application + "/" + address.substring("workloads.".length());
    List<String> command = keys.getJsonArray("command").stream().map(String.class::cast).toList();
    if (!Path.of(command.getFirst()).isAbsolute()) {
      return Future.failedFuture(new IllegalStateException(address + " runs " + command.getFirst()
          + ", which is not an absolute path."));
    }
    String folder = Path.of(projectFolder).resolve(keys.getString("dir", data)).normalize().toString();
    CommandLine.Builder commandLine = CommandLine.newBuilder().setProgram(command.getFirst()).addAllArguments(command
        .subList(1, command.size())).setWorkingFolder(folder).putEnvironment("DATA_DIR", data).putEnvironment(
            "CLOUDEKO_ENVIRONMENT", environment);
    if (!ports.isEmpty()) {
      commandLine.putEnvironment("PORT", String.valueOf(ports.getInteger(ports.fieldNames().iterator().next())));
    }
    keys.getJsonObject("env", new JsonObject()).forEach(variable -> commandLine.putEnvironment(variable.getKey(),
        (String) variable.getValue()));
    JsonObject attributes = new JsonObject().put("data", data).put("stop", keys.getString("stop", "10s"));
    boolean isOnce = keys.getString("run").equals("once");
    Future<Process> started = supervisor.startProcess(StartProcessRequest.newBuilder().setId(processId)
        .setCommandLine(commandLine).setRestartPolicy(isOnce ? RestartPolicy.RESTART_POLICY_NEVER
            : RestartPolicy.RESTART_POLICY_ALWAYS)
        .build()).recover(
            failure -> Future.failedFuture(new IllegalStateException(address
                + " cannot start: " + failure.getMessage(), failure)));
    if (isOnce) {
      return started.compose(_ -> supervisor.waitProcess(WaitProcessRequest.newBuilder().setId(processId).build()))
          .compose(process -> process.hasExitCode() && process.getExitCode() == 0 ? Future.succeededFuture(attributes
              .copy().put("exit", 0))
              : Future.failedFuture(new IllegalStateException(address + (process.hasExitCode()
                  ? " exited with code " + process.getExitCode() + "."
                  : " stopped before it exited."))));
    }
    if (!ports.isEmpty()) {
      attributes.put("ports", ports).put("url", "http://127.0.0.1:" + ports.getInteger(ports.fieldNames().iterator()
          .next()));
    }
    return started.compose(process -> readyCheck.await(address, processId, keys.getJsonObject("ready"), ports, folder)
        .map(attributes.copy().put("pid", process.getPid())));
  }
}
