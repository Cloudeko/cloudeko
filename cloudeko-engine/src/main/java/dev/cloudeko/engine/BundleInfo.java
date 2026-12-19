package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The bundle an immutable environment runs from.
 */
@DataObject
@JsonGen(publicConverter = false)
public class BundleInfo {

  private String application;
  private String version;
  private Target target;
  private String digest;

  public BundleInfo() {
  }

  public BundleInfo(JsonObject json) {
    BundleInfoConverter.fromJson(json, this);
  }

  /**
   * @return the application's name
   */
  public String getApplication() {
    return application;
  }

  /**
   * Set the application's name.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public BundleInfo setApplication(String application) {
    this.application = application;
    return this;
  }

  /**
   * @return the application's version
   */
  public String getVersion() {
    return version;
  }

  /**
   * Set the application's version.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public BundleInfo setVersion(String version) {
    this.version = version;
    return this;
  }

  /**
   * @return the target it was built for
   */
  public Target getTarget() {
    return target;
  }

  /**
   * Set the target it was built for.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public BundleInfo setTarget(Target target) {
    this.target = target;
    return this;
  }

  /**
   * @return the sha256 of its archive
   */
  public String getDigest() {
    return digest;
  }

  /**
   * Set the sha256 of its archive.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public BundleInfo setDigest(String digest) {
    this.digest = digest;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    BundleInfoConverter.toJson(this, json);
    return json;
  }
}
