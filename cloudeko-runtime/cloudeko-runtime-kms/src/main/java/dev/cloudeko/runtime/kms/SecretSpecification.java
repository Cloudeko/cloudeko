package dev.cloudeko.runtime.kms;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The keys of a secret.
 */
@DataObject
@JsonGen(publicConverter = false)
public class SecretSpecification {

  private String description;

  public SecretSpecification() {
  }

  public SecretSpecification(JsonObject json) {
    SecretSpecificationConverter.fromJson(json, this);
  }

  public String getDescription() {
    return description;
  }

  public SecretSpecification setDescription(String description) {
    this.description = description;
    return this;
  }
}
