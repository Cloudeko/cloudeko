package dev.cloudeko.plan;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * A package version that a plan installs: the value it sets for the version variable of the package, and the URL and
 * SHA-256 digest that it adds to the {@code ArtifactLock} of the project.
 */
@DataObject
@JsonGen(publicConverter = false)
public class PackageChange {

  private String name;
  private String version;
  private String previousVersion;
  private String url;
  private String digest;

  public PackageChange() {
  }

  public PackageChange(JsonObject json) {
    PackageChangeConverter.fromJson(json, this);
  }

  public String getName() {
    return name;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public PackageChange setName(String name) {
    this.name = name;
    return this;
  }

  public String getVersion() {
    return version;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public PackageChange setVersion(String version) {
    this.version = version;
    return this;
  }

  /**
   * @return the version installed before, or {@code null} when there was none
   */
  public String getPreviousVersion() {
    return previousVersion;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public PackageChange setPreviousVersion(String previousVersion) {
    this.previousVersion = previousVersion;
    return this;
  }

  /**
   * @return the artifact URL for this version
   */
  public String getUrl() {
    return url;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public PackageChange setUrl(String url) {
    this.url = url;
    return this;
  }

  /**
   * @return the SHA-256 digest of the file at the URL, such as {@code sha256:9f2c...}
   */
  public String getDigest() {
    return digest;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public PackageChange setDigest(String digest) {
    this.digest = digest;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    PackageChangeConverter.toJson(this, json);
    return json;
  }
}
