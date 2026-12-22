package dev.cloudeko.plan;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * The changes that an apply made, and the state serial it wrote.
 */
@DataObject
@JsonGen(publicConverter = false)
public class ApplyResult {

  private List<ResourceChange> changes = List.of();
  private long serial;

  public ApplyResult() {
  }

  public ApplyResult(JsonObject json) {
    ApplyResultConverter.fromJson(json, this);
  }

  /**
   * @return the changes it applied, in plan order, without a change that was planned again once its keys were known
   * and then had nothing to change
   */
  public List<ResourceChange> getChanges() {
    return changes;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ApplyResult setChanges(List<ResourceChange> changes) {
    this.changes = changes;
    return this;
  }

  /**
   * @return the serial of the last state it wrote
   */
  public long getSerial() {
    return serial;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ApplyResult setSerial(long serial) {
    this.serial = serial;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    ApplyResultConverter.toJson(this, json);
    return json;
  }
}
