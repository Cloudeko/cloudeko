package dev.cloudeko.runtime.supervisor;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.ReadyTimeout;
import dev.cloudeko.model.annotation.RestartPolicy;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.StopTimeout;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.ValueMap;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.ResourceType;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The resource type of the section {@code workloads}. A workload has a {@link RestartPolicy} and a {@link Command}. A
 * workload that runs always also has a {@link ReadyCheck}, and can have a {@link ReadyTimeout}. A workload that runs
 * once has neither.
 */
public final class WorkloadType implements ResourceType<Workload, WorkloadSpecification, WorkloadStatus> {

  private static final String DURATION = "[0-9]+(ms|s|m)";
  private static final String HTTP_URL = "https?://[^\\s/]+(/\\S*)?";
  private static final String TCP_ADDRESS = "(\\[[0-9A-Fa-f:]+]|[^\\s:\\[\\]]+):([1-9][0-9]{0,3}|[1-5][0-9]{4}"
      + "|6[0-4][0-9]{3}|65[0-4][0-9]{2}|655[0-2][0-9]|6553[0-5])";

  @Override
  public String getSection() {
    return "workloads";
  }

  @Override
  public Class<Workload> getResourceClass() {
    return Workload.class;
  }

  @Override
  public Set<String> getSensitive() {
    return Set.of();
  }

  @Override
  public WorkloadSpecification specify(Workload workload, KeyReader reader) {
    RestartPolicy policy = workload.getAnnotation(RestartPolicy.class);
    Command command = workload.getAnnotation(Command.class);
    if (policy == null || command == null) {
      throw new ProjectException(workload.getLocation(), workload.getAddress() + " has no " + (policy == null ? "run."
          : "command."));
    }
    String run = reader.text("run", policy.run());
    checkRun(workload, policy, run);
    List<String> arguments = reader.textList("command", command.arguments());
    if (arguments != null && arguments.isEmpty()) {
      throw new ProjectException(command.arguments().getLocation(), workload.getAddress() + ".command is empty.");
    }
    WorkingDirectory dir = workload.getAnnotation(WorkingDirectory.class);
    SearchPath path = workload.getAnnotation(SearchPath.class);
    ReadyCheck ready = workload.getAnnotation(ReadyCheck.class);
    ReadyTimeout timeout = workload.getAnnotation(ReadyTimeout.class);
    return new WorkloadSpecification().setRun(run)
        .setCommand(arguments)
        .setPath(path == null ? List.of() : reader.textList("path", path.folders()))
        .setDir(dir == null ? null : reader.text("dir", dir.path()))
        .setEnv(environmentVariables(workload, reader))
        .setReady(ready == null ? null
            : readiness(workload, ready, timeout, reader.textMap("ready", readyMap(ready,
                timeout))))
        .setStop(stop(workload, reader));
  }

  @Override
  public WorkloadStatus attributesFromJson(JsonObject json) {
    return new WorkloadStatus(json);
  }

  @Override
  public JsonObject toJson(WorkloadStatus attributes) {
    return attributes.toJson();
  }

  private void checkRun(Workload workload, RestartPolicy policy, String run) {
    if (run == null) {
      return;
    }
    if (!run.equals("always") && !run.equals("once")) {
      throw new ProjectException(policy.run().getLocation(), workload.getAddress() + ".run must be always or once.");
    }
    boolean hasReady = workload.getAnnotation(ReadyCheck.class) != null;
    if (run.equals("once") && (hasReady || workload.getAnnotation(ReadyTimeout.class) != null)) {
      throw new ProjectException(workload.getLocation(), workload.getAddress()
          + " runs once, so it cannot have a ready check.");
    }
    if (run.equals("always") && !hasReady) {
      throw new ProjectException(workload.getLocation(), workload.getAddress()
          + " runs always, so it requires a ready check: ready: {http: <URL>}, {tcp: <HOST>:<PORT>}, or "
          + "{socket: <PATH>}.");
    }
  }

  private Map<String, String> environmentVariables(Workload workload, KeyReader reader) {
    List<EnvironmentVariable> variables = workload.getAnnotations(EnvironmentVariable.class);
    if (variables.isEmpty()) {
      return Map.of();
    }
    ValueMap<String> env = new ValueMap<>();
    variables.forEach(variable -> env.put(variable.name(), variable.value()));
    return reader.textMap("env", env);
  }

  private String stop(Workload workload, KeyReader reader) {
    StopTimeout stop = workload.getAnnotation(StopTimeout.class);
    String timeout = stop == null ? null : reader.text("stop", stop.duration());
    if (timeout != null && !timeout.matches(DURATION)) {
      throw new ProjectException(stop.duration().getLocation(), workload.getAddress()
          + ".stop must be a number with ms, s or m, such as 10s.");
    }
    return timeout;
  }

  private ValueMap<String> readyMap(ReadyCheck ready, ReadyTimeout timeout) {
    ValueMap<String> check = switch (ready) {
      case HttpReadyCheck http -> new ValueMap<String>().put("http", http.url());
      case TcpReadyCheck tcp -> new ValueMap<String>().put("tcp", tcp.address());
      case SocketReadyCheck socket -> new ValueMap<String>().put("socket", socket.path());
    };
    return timeout == null ? check : check.put("timeout", timeout.duration());
  }

  private WorkloadReady readiness(Workload workload, ReadyCheck ready, ReadyTimeout timeout,
      Map<String, String> check) {
    if (check == null) {
      return null;
    }
    if (timeout != null && !check.get("timeout").matches(DURATION)) {
      throw new ProjectException(timeout.duration().getLocation(), workload.getAddress()
          + ".ready.timeout must be a number with ms, s or m, such as 60s.");
    }
    String http = check.get("http");
    String tcp = check.get("tcp");
    if (http != null && !http.matches(HTTP_URL) || tcp != null && !tcp.matches(TCP_ADDRESS)) {
      throw new ProjectException(ready.getValues().getFirst().getLocation(), workload.getAddress() + ".ready."
          + (http != null ? "http is " + http + ", which is not an http:// or https:// URL."
              : "tcp is " + tcp + ", which is not <HOST>:<PORT>."));
    }
    return new WorkloadReady().setHttp(http).setTcp(tcp).setSocket(check.get("socket")).setTimeout(check.get(
        "timeout"));
  }
}
