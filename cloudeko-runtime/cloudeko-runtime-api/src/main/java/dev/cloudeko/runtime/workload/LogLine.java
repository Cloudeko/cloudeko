package dev.cloudeko.runtime.workload;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.time.Instant;

/**
 * One line that a workload wrote.
 */
@DataObject
@JsonGen(publicConverter = false)
public class LogLine {

  private String workload;
  private LogStream stream;
  private Instant time;
  private String text;

  public LogLine() {
  }

  public LogLine(JsonObject json) {
    LogLineConverter.fromJson(json, this);
  }

  /**
   * @return the name of the workload that wrote it
   */
  public String getWorkload() {
    return workload;
  }

  /**
   * Set the name of the workload that wrote it.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LogLine setWorkload(String workload) {
    this.workload = workload;
    return this;
  }

  /**
   * @return whether it went to standard output or standard error
   */
  public LogStream getStream() {
    return stream;
  }

  /**
   * Set whether it went to standard output or standard error.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LogLine setStream(LogStream stream) {
    this.stream = stream;
    return this;
  }

  /**
   * @return when the supervisor read it
   */
  public Instant getTime() {
    return time;
  }

  /**
   * Set when the supervisor read it.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LogLine setTime(Instant time) {
    this.time = time;
    return this;
  }

  /**
   * @return the line, without its line break
   */
  public String getText() {
    return text;
  }

  /**
   * Set the line, without its line break.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LogLine setText(String text) {
    this.text = text;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    LogLineConverter.toJson(this, json);
    return json;
  }
}
