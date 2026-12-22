package dev.cloudeko.runtime.kms;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The attributes of a secret: its value, which is sensitive.
 */
@DataObject
@JsonGen(publicConverter = false)
public class SecretStatus {

  private String value;

  public SecretStatus() {
  }

  public SecretStatus(JsonObject json) {
    SecretStatusConverter.fromJson(json, this);
  }

  public String getValue() {
    return value;
  }

  public SecretStatus setValue(String value) {
    this.value = value;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    SecretStatusConverter.toJson(this, json);
    return json;
  }
}
