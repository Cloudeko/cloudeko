package dev.cloudeko.runtime.artifacts;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The attributes of an artifact.
 */
@DataObject
@JsonGen(publicConverter = false)
public class ArtifactStatus {

  private String dir;
  private String digest;

  public ArtifactStatus() {
  }

  public ArtifactStatus(JsonObject json) {
    ArtifactStatusConverter.fromJson(json, this);
  }

  public String getDir() {
    return dir;
  }

  public ArtifactStatus setDir(String dir) {
    this.dir = dir;
    return this;
  }

  public String getDigest() {
    return digest;
  }

  public ArtifactStatus setDigest(String digest) {
    this.digest = digest;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    ArtifactStatusConverter.toJson(this, json);
    return json;
  }
}
