package dev.cloudeko.runtime.local;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The attributes of a build: {@code dir}, the absolute path of the folder that holds its outputs at their paths,
 * {@code key}, the digest of everything it reads, and {@code digest}, the digest of its outputs. In a project folder,
 * {@code dir} is the build's entry in the build cache, {@code <DATA>/cache/builds/<KEY>/}, which a later build never
 * changes. In a bundle, it is the build's folder in the bundle.
 */
@DataObject
@JsonGen(publicConverter = false)
public class BuildStatus {

  private String dir;
  private String key;
  private String digest;

  public BuildStatus() {
  }

  public BuildStatus(JsonObject json) {
    BuildStatusConverter.fromJson(json, this);
  }

  public String getDir() {
    return dir;
  }

  public BuildStatus setDir(String dir) {
    this.dir = dir;
    return this;
  }

  public String getKey() {
    return key;
  }

  public BuildStatus setKey(String key) {
    this.key = key;
    return this;
  }

  public String getDigest() {
    return digest;
  }

  public BuildStatus setDigest(String digest) {
    this.digest = digest;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    BuildStatusConverter.toJson(this, json);
    return json;
  }
}
