package dev.cloudeko.update;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.Map;

/**
 * One package version, with the SHA-256 digest of its artifact for each target it supports.
 */
@DataObject
@JsonGen(publicConverter = false)
public class PackageVersion {

  private String version;
  private String notes;
  private Map<String, String> digests = Map.of();

  public PackageVersion() {
  }

  public PackageVersion(JsonObject json) {
    PackageVersionConverter.fromJson(json, this);
  }

  public String getVersion() {
    return version;
  }

  public PackageVersion setVersion(String version) {
    this.version = version;
    return this;
  }

  /**
   * @return the release notes, or {@code null}
   */
  public String getNotes() {
    return notes;
  }

  public PackageVersion setNotes(String notes) {
    this.notes = notes;
    return this;
  }

  /**
   * @return the artifact digest, such as {@code sha256:9f2c...}, for each target, such as {@code linux-x64}
   */
  public Map<String, String> getDigests() {
    return digests;
  }

  public PackageVersion setDigests(Map<String, String> digests) {
    this.digests = digests;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    PackageVersionConverter.toJson(this, json);
    return json;
  }
}
