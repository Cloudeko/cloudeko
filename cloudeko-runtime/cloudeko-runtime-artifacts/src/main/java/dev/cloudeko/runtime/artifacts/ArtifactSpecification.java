package dev.cloudeko.runtime.artifacts;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;

/**
 * The keys of an artifact.
 */
@DataObject
@JsonGen(publicConverter = false)
public class ArtifactSpecification {

  private String path;
  private String url;
  private Integer strip;

  public ArtifactSpecification() {
  }

  public ArtifactSpecification(JsonObject json) {
    ArtifactSpecificationConverter.fromJson(json, this);
  }

  public String getPath() {
    return path;
  }

  public ArtifactSpecification setPath(String path) {
    this.path = path;
    return this;
  }

  public String getUrl() {
    return url;
  }

  public ArtifactSpecification setUrl(String url) {
    this.url = url;
    return this;
  }

  public Integer getStrip() {
    return strip;
  }

  public ArtifactSpecification setStrip(Integer strip) {
    this.strip = strip;
    return this;
  }
}
