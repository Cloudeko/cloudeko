package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * What lock wrote into cloudeko.lock.
 */
@DataObject
@JsonGen(publicConverter = false)
public class LockResult {

  private List<Pin> pins;

  public LockResult() {
  }

  public LockResult(JsonObject json) {
    LockResultConverter.fromJson(json, this);
  }

  /**
   * @return every artifact for every target
   */
  public List<Pin> getPins() {
    return pins;
  }

  /**
   * Set every artifact for every target.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public LockResult setPins(List<Pin> pins) {
    this.pins = pins;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    LockResultConverter.toJson(this, json);
    return json;
  }
}
