package dev.cloudeko.runtime.local;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * The keys of a build. A key is {@code null} when it is unknown. A build without {@code inputs} has the inputs
 * {@code [$DEFAULT]}.
 */
@DataObject
@JsonGen(publicConverter = false)
public class BuildSpecification {

  private String dir;
  private List<String> command;
  private List<String> path;
  private Map<String, String> env;
  private List<String> inputs;
  private List<String> outputs;

  public BuildSpecification() {
  }

  public BuildSpecification(JsonObject json) {
    BuildSpecificationConverter.fromJson(json, this);
  }

  /**
   * @return its folder, relative to the project folder or absolute
   */
  public String getDir() {
    return dir;
  }

  public BuildSpecification setDir(String dir) {
    this.dir = dir;
    return this;
  }

  public List<String> getCommand() {
    return command;
  }

  public BuildSpecification setCommand(List<String> command) {
    this.command = command;
    return this;
  }

  /**
   * @return the folders put before {@code PATH} for its command
   */
  public List<String> getPath() {
    return path;
  }

  public BuildSpecification setPath(List<String> path) {
    this.path = path;
    return this;
  }

  public Map<String, String> getEnv() {
    return env;
  }

  public BuildSpecification setEnv(Map<String, String> env) {
    this.env = env;
    return this;
  }

  public List<String> getInputs() {
    return inputs;
  }

  public BuildSpecification setInputs(List<String> inputs) {
    this.inputs = inputs;
    return this;
  }

  public List<String> getOutputs() {
    return outputs;
  }

  public BuildSpecification setOutputs(List<String> outputs) {
    this.outputs = outputs;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    BuildSpecificationConverter.toJson(this, json);
    return json;
  }
}
