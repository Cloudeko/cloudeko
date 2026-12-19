package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * A plan, an apply or a failure of an environment.
 */
@DataObject
@JsonGen(publicConverter = false)
public class EnvironmentEvent {

  private EnvironmentEventType type;
  private List<Change> changes;
  private String address;
  private String message;

  public EnvironmentEvent() {
  }

  public EnvironmentEvent(JsonObject json) {
    EnvironmentEventConverter.fromJson(json, this);
  }

  /**
   * @return what happened
   */
  public EnvironmentEventType getType() {
    return type;
  }

  /**
   * Set what happened.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EnvironmentEvent setType(EnvironmentEventType type) {
    this.type = type;
    return this;
  }

  /**
   * @return the changes, for PLANNED and APPLIED
   */
  public List<Change> getChanges() {
    return changes;
  }

  /**
   * Set the changes, for PLANNED and APPLIED.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EnvironmentEvent setChanges(List<Change> changes) {
    this.changes = changes;
    return this;
  }

  /**
   * @return the resource that failed, for FAILED
   */
  public String getAddress() {
    return address;
  }

  /**
   * Set the resource that failed, for FAILED.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EnvironmentEvent setAddress(String address) {
    this.address = address;
    return this;
  }

  /**
   * @return the error, for FAILED
   */
  public String getMessage() {
    return message;
  }

  /**
   * Set the error, for FAILED.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public EnvironmentEvent setMessage(String message) {
    this.message = message;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    EnvironmentEventConverter.toJson(this, json);
    return json;
  }
}
