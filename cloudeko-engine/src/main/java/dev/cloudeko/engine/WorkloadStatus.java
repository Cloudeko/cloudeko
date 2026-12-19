package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.Map;

/**
 * A workload as its supervisor and the engine know it.
 */
@DataObject
@JsonGen(publicConverter = false)
public class WorkloadStatus {

  private WorkloadState state;
  private String url;
  private Map<String, Integer> ports;
  private Long pid;
  private Integer exitCode;
  private int restarts;

  public WorkloadStatus() {
  }

  public WorkloadStatus(JsonObject json) {
    WorkloadStatusConverter.fromJson(json, this);
  }

  /**
   * @return its state
   */
  public WorkloadState getState() {
    return state;
  }

  /**
   * Set its state.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setState(WorkloadState state) {
    this.state = state;
    return this;
  }

  /**
   * @return http://127.0.0.1:PORT of its first port, or null
   */
  public String getUrl() {
    return url;
  }

  /**
   * Set http://127.0.0.1:PORT of its first port, or null.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setUrl(String url) {
    this.url = url;
    return this;
  }

  /**
   * @return each port's number, by name
   */
  public Map<String, Integer> getPorts() {
    return ports;
  }

  /**
   * Set each port's number, by name.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setPorts(Map<String, Integer> ports) {
    this.ports = ports;
    return this;
  }

  /**
   * @return the process ID, or null when it does not run
   */
  public Long getPid() {
    return pid;
  }

  /**
   * Set the process ID, or null when it does not run.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setPid(Long pid) {
    this.pid = pid;
    return this;
  }

  /**
   * @return the exit code of a once, or null
   */
  public Integer getExitCode() {
    return exitCode;
  }

  /**
   * Set the exit code of a once, or null.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setExitCode(Integer exitCode) {
    this.exitCode = exitCode;
    return this;
  }

  /**
   * @return how often the supervisor started it again
   */
  public int getRestarts() {
    return restarts;
  }

  /**
   * Set how often the supervisor started it again.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public WorkloadStatus setRestarts(int restarts) {
    this.restarts = restarts;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    WorkloadStatusConverter.toJson(this, json);
    return json;
  }
}
