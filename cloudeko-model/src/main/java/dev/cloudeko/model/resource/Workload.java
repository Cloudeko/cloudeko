package dev.cloudeko.model.resource;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.ReadyTimeout;
import dev.cloudeko.model.annotation.RestartPolicy;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.StopTimeout;
import dev.cloudeko.model.annotation.WaitFor;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import java.util.List;
import java.util.Map;

/**
 * A process that runs {@code always} or {@code once}, in {@code workloads}. Its attributes are {@code data}, its own
 * data folder, {@code runtime}, its own folder for sockets and other runtime files, {@code pid}, {@code exit}, the exit
 * code when it runs once, and {@code stop}, the stop timeout it was started with. Each setter returns the workload, and
 * a setter for a key with one value replaces that value.
 */
public class Workload extends Resource {

  public Workload(String name) {
    super(new ResourceAddress("workloads", name));
    addAttribute("data", ValueType.TEXT);
    addAttribute("runtime", ValueType.TEXT);
    addAttribute("pid", ValueType.INTEGER);
    addAttribute("exit", ValueType.INTEGER);
    addAttribute("stop", ValueType.TEXT);
  }

  /**
   * @param run {@code always} or {@code once}
   */
  public Workload setRun(String run) {
    return setRun(new Literal<>(run));
  }

  /**
   * @param run {@code always} or {@code once}
   */
  public Workload setRun(Value<String> run) {
    replace(RestartPolicy.class, new RestartPolicy(run));
    return this;
  }

  public Workload setCommand(List<String> command) {
    return setCommand(new Literal<>(command));
  }

  public Workload setCommand(Value<List<String>> command) {
    replace(Command.class, new Command(command));
    return this;
  }

  public Workload setDir(String dir) {
    return setDir(new Literal<>(dir));
  }

  public Workload setDir(Value<String> dir) {
    replace(WorkingDirectory.class, new WorkingDirectory(dir));
    return this;
  }

  /**
   * @param path the folders put before {@code PATH} for the command
   */
  public Workload setPath(List<String> path) {
    return setPath(new Literal<>(path));
  }

  /**
   * @param path the folders put before {@code PATH} for the command
   */
  public Workload setPath(Value<List<String>> path) {
    replace(SearchPath.class, new SearchPath(path));
    return this;
  }

  /**
   * Sets an environment variable, and replaces one with the same name.
   */
  public Workload setEnv(String name, String value) {
    return setEnv(name, new Literal<>(value));
  }

  /**
   * Sets an environment variable, and replaces one with the same name.
   */
  public Workload setEnv(String name, Value<String> value) {
    getAnnotations(EnvironmentVariable.class).stream()
        .filter(variable -> variable.name().equals(name))
        .forEach(this::remove);
    annotate(new EnvironmentVariable(name, value));
    return this;
  }

  /**
   * Sets each entry of a map as an environment variable.
   */
  public Workload setEnv(Map<String, String> env) {
    env.forEach(this::setEnv);
    return this;
  }

  /**
   * Sets the ready check, and replaces any other ready check.
   */
  public Workload setReady(ReadyCheck ready) {
    replace(ReadyCheck.class, ready);
    return this;
  }

  /**
   * @param timeout how long an apply waits for the ready check to pass, such as {@code 60s}
   */
  public Workload setReadyTimeout(String timeout) {
    return setReadyTimeout(new Literal<>(timeout));
  }

  /**
   * @param timeout how long an apply waits for the ready check to pass, such as {@code 60s}
   */
  public Workload setReadyTimeout(Value<String> timeout) {
    replace(ReadyTimeout.class, new ReadyTimeout(timeout));
    return this;
  }

  /**
   * @param stop how long a stop waits for the process to exit, such as {@code 10s}
   */
  public Workload setStop(String stop) {
    return setStop(new Literal<>(stop));
  }

  /**
   * @param stop how long a stop waits for the process to exit, such as {@code 10s}
   */
  public Workload setStop(Value<String> stop) {
    replace(StopTimeout.class, new StopTimeout(stop));
    return this;
  }

  /**
   * Orders the workload after a resource, without reading any of its attributes.
   */
  public Workload waitFor(Resource resource) {
    annotate(new WaitFor(resource.getAddress()));
    return this;
  }

  public AttributeReference<String> getData() {
    return getAttribute("data");
  }

  /**
   * @return its folder for sockets and other runtime files, which is created before it starts and removed when it
   * stops
   */
  public AttributeReference<String> getRuntime() {
    return getAttribute("runtime");
  }

  public AttributeReference<Integer> getPid() {
    return getAttribute("pid");
  }

  /**
   * @return the exit code, when the workload runs once
   */
  public AttributeReference<Integer> getExit() {
    return getAttribute("exit");
  }
}
