package dev.cloudeko.runtime.supervisor;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.format.SnakeCase;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * The keys of a workload.
 */
@DataObject
@JsonGen(publicConverter = false, jsonPropertyNameFormatter = SnakeCase.class)
public class WorkloadSpecification {

  private String run;
  private List<String> command;
  private List<String> path;
  private String dir;
  private Map<String, String> env;
  private WorkloadReady ready;
  private String stop;

  public WorkloadSpecification() {
  }

  public WorkloadSpecification(JsonObject json) {
    WorkloadSpecificationConverter.fromJson(json, this);
  }

  public String getRun() {
    return run;
  }

  public WorkloadSpecification setRun(String run) {
    this.run = run;
    return this;
  }

  public List<String> getCommand() {
    return command;
  }

  public WorkloadSpecification setCommand(List<String> command) {
    this.command = command;
    return this;
  }

  public String getDir() {
    return dir;
  }

  public WorkloadSpecification setDir(String dir) {
    this.dir = dir;
    return this;
  }

  public Map<String, String> getEnv() {
    return env;
  }

  public WorkloadSpecification setEnv(Map<String, String> env) {
    this.env = env;
    return this;
  }

  /**
   * @return the folders put before {@code PATH}, where its program is looked up
   */
  public List<String> getPath() {
    return path;
  }

  public WorkloadSpecification setPath(List<String> path) {
    this.path = path;
    return this;
  }

  public WorkloadReady getReady() {
    return ready;
  }

  public WorkloadSpecification setReady(WorkloadReady ready) {
    this.ready = ready;
    return this;
  }

  public String getStop() {
    return stop;
  }

  public WorkloadSpecification setStop(String stop) {
    this.stop = stop;
    return this;
  }
}
