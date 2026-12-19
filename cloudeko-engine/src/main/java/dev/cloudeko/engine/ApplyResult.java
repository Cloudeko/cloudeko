package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * What an apply did.
 */
@DataObject
@JsonGen(publicConverter = false)
public class ApplyResult {

  private List<Change> changes;
  private long serial;

  public ApplyResult() {
  }

  public ApplyResult(JsonObject json) {
    ApplyResultConverter.fromJson(json, this);
  }

  /**
   * @return the changes that were applied
   */
  public List<Change> getChanges() {
    return changes;
  }

  /**
   * Set the changes that were applied.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public ApplyResult setChanges(List<Change> changes) {
    this.changes = changes;
    return this;
  }

  /**
   * @return the serial of the state it wrote
   */
  public long getSerial() {
    return serial;
  }

  /**
   * Set the serial of the state it wrote.
   *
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
