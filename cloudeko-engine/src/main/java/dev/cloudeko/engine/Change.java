package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * One change of a plan.
 */
@DataObject
@JsonGen(publicConverter = false)
public class Change {

  private ChangeAction action;
  private String address;
  private List<String> reasons;
  private JsonObject before;
  private JsonObject after;

  public Change() {
  }

  public Change(JsonObject json) {
    ChangeConverter.fromJson(json, this);
  }

  /**
   * @return what the change does
   */
  public ChangeAction getAction() {
    return action;
  }

  /**
   * Set what the change does.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Change setAction(ChangeAction action) {
    this.action = action;
    return this;
  }

  /**
   * @return the resource, such as workloads.weather
   */
  public String getAddress() {
    return address;
  }

  /**
   * Set the resource, such as workloads.weather.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Change setAddress(String address) {
    this.address = address;
    return this;
  }

  /**
   * @return the keys that cause it
   */
  public List<String> getReasons() {
    return reasons;
  }

  /**
   * Set the keys that cause it.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Change setReasons(List<String> reasons) {
    this.reasons = reasons;
    return this;
  }

  /**
   * @return the resource's attributes before, or null when it is created
   */
  public JsonObject getBefore() {
    return before;
  }

  /**
   * Set the resource's attributes before, or null when it is created.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Change setBefore(JsonObject before) {
    this.before = before;
    return this;
  }

  /**
   * @return its keys after, or null when it is deleted
   */
  public JsonObject getAfter() {
    return after;
  }

  /**
   * Set its keys after, or null when it is deleted.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Change setAfter(JsonObject after) {
    this.after = after;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    ChangeConverter.toJson(this, json);
    return json;
  }
}
