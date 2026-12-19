package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A target: the value of each label, such as {@code {os=linux, arch=x64, env=production}}. Two targets are equal when
 * their labels are.
 */
@DataObject
@JsonGen(publicConverter = false)
public class Target {

  private Map<String, String> labels = new LinkedHashMap<>();

  public Target() {
  }

  public Target(Target other) {
    labels = new LinkedHashMap<>(other.labels);
  }

  public Target(JsonObject json) {
    this();
    TargetConverter.fromJson(json, this);
  }

  /**
   * @return each label's value, in the order they were added
   */
  public Map<String, String> getLabels() {
    return labels;
  }

  /**
   * Set each label's value.
   *
   * @param labels each label's value
   * @return a reference to this, so the API can be used fluently
   */
  public Target setLabels(Map<String, String> labels) {
    this.labels = new LinkedHashMap<>(labels);
    return this;
  }

  /**
   * Set the value of a label.
   *
   * @param label the label, such as {@code os}
   * @param value its value, such as {@code linux}
   * @return a reference to this, so the API can be used fluently
   */
  public Target addLabel(String label, String value) {
    labels.put(label, value);
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    TargetConverter.toJson(this, json);
    return json;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Target target && labels.equals(target.labels);
  }

  @Override
  public int hashCode() {
    return labels.hashCode();
  }

  /**
   * Returns its labels as {@code {os=linux, arch=x64}}.
   */
  @Override
  public String toString() {
    return labels.toString();
  }
}
