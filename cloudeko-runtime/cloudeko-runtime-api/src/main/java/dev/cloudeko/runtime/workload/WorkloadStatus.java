package dev.cloudeko.runtime.workload;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The status of a workload, as the state stores it, and as the supervisor reports it when the status is read.
 */
@DataObject
@JsonGen(publicConverter = false)
public class WorkloadStatus {

  private WorkloadState state;
  private String data;
  private String runtime;
  private Long pid;
  private Integer exit;
  private String stop;
  private Integer restarts;

  public WorkloadStatus() {
  }

  public WorkloadStatus(JsonObject json) {
    WorkloadStatusConverter.fromJson(json, this);
  }

  /**
   * @return its state, which only a status read from the supervisor has
   */
  public WorkloadState getState() {
    return state;
  }

  /**
   * Set its state, which only a status read from the supervisor has.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setState(WorkloadState state) {
    this.state = state;
    return this;
  }

  /**
   * @return the folder it runs in
   */
  public String getData() {
    return data;
  }

  /**
   * Set the folder it runs in.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setData(String data) {
    this.data = data;
    return this;
  }

  /**
   * @return its folder for sockets and other runtime files
   */
  public String getRuntime() {
    return runtime;
  }

  /**
   * Set its folder for sockets and other runtime files.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setRuntime(String runtime) {
    this.runtime = runtime;
    return this;
  }

  /**
   * @return the process ID, or {@code null} when it does not run
   */
  public Long getPid() {
    return pid;
  }

  /**
   * Set the process ID, or {@code null} when it does not run.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setPid(Long pid) {
    this.pid = pid;
    return this;
  }

  /**
   * @return the exit code of a {@code run: once} workload, or {@code null}
   */
  public Integer getExit() {
    return exit;
  }

  /**
   * Set the exit code of a {@code run: once} workload, or {@code null}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setExit(Integer exit) {
    this.exit = exit;
    return this;
  }

  /**
   * @return how long it has to stop, such as {@code 10s}
   */
  public String getStop() {
    return stop;
  }

  /**
   * Set how long it has to stop, such as {@code 10s}.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setStop(String stop) {
    this.stop = stop;
    return this;
  }

  /**
   * @return the number of times the supervisor started it again, which only a status read from the supervisor has
   */
  public Integer getRestarts() {
    return restarts;
  }

  /**
   * Set the number of times the supervisor started it again, which only a status read from the supervisor has.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setRestarts(Integer restarts) {
    this.restarts = restarts;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    WorkloadStatusConverter.toJson(this, json);
    return json;
  }
}
