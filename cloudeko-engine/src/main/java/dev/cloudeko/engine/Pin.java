package dev.cloudeko.engine;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * An artifact pinned for one target.
 */
@DataObject
@JsonGen(publicConverter = false)
public class Pin {

  private String address;
  private Target target;
  private String url;
  private long size;
  private String digest;

  public Pin() {
  }

  public Pin(JsonObject json) {
    PinConverter.fromJson(json, this);
  }

  /**
   * @return the artifact, such as artifacts.java
   */
  public String getAddress() {
    return address;
  }

  /**
   * Set the artifact, such as artifacts.java.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Pin setAddress(String address) {
    this.address = address;
    return this;
  }

  /**
   * @return the target
   */
  public Target getTarget() {
    return target;
  }

  /**
   * Set the target.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Pin setTarget(Target target) {
    this.target = target;
    return this;
  }

  /**
   * @return where it is downloaded from
   */
  public String getUrl() {
    return url;
  }

  /**
   * Set where it is downloaded from.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Pin setUrl(String url) {
    this.url = url;
    return this;
  }

  /**
   * @return its size in bytes
   */
  public long getSize() {
    return size;
  }

  /**
   * Set its size in bytes.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Pin setSize(long size) {
    this.size = size;
    return this;
  }

  /**
   * @return its sha256
   */
  public String getDigest() {
    return digest;
  }

  /**
   * Set its sha256.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Pin setDigest(String digest) {
    this.digest = digest;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    PinConverter.toJson(this, json);
    return json;
  }
}
