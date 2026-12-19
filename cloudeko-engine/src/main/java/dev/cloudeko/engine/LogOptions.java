package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * What to read of a workload's output.
 */
@DataObject
@JsonGen(publicConverter = false)
public class LogOptions {

  private boolean follow;
  private int lines;

  public LogOptions() {
  }

  public LogOptions(JsonObject json) {
    LogOptionsConverter.fromJson(json, this);
  }

  /**
   * @return whether to keep reading new output
   */
  public boolean isFollow() {
    return follow;
  }

  /**
   * Set whether to keep reading new output.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LogOptions setFollow(boolean follow) {
    this.follow = follow;
    return this;
  }

  /**
   * @return how many of the last lines to start with
   */
  public int getLines() {
    return lines;
  }

  /**
   * Set how many of the last lines to start with.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LogOptions setLines(int lines) {
    this.lines = lines;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    LogOptionsConverter.toJson(this, json);
    return json;
  }
}
