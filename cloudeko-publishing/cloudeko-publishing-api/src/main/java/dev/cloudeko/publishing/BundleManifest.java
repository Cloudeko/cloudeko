package dev.cloudeko.publishing;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The manifest {@code bundle.json} of a bundle: the application, its version, the target it was built for, and the
 * digest of each file and folder it contains.
 */
@DataObject
@JsonGen(publicConverter = false)
public class BundleManifest {

  /**
   * The file name of the manifest in the bundle folder.
   */
  public static final String FILE = "bundle.json";

  private String application;
  private String version;
  private Map<String, String> target;
  private Map<String, String> files = new LinkedHashMap<>();

  public BundleManifest() {
  }

  public BundleManifest(JsonObject json) {
    BundleManifestConverter.fromJson(json, this);
  }

  public String getApplication() {
    return application;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public BundleManifest setApplication(String application) {
    this.application = application;
    return this;
  }

  public String getVersion() {
    return version;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public BundleManifest setVersion(String version) {
    this.version = version;
    return this;
  }

  /**
   * @return the labels of the target it was built for, without {@code env}
   */
  public Map<String, String> getTarget() {
    return target;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public BundleManifest setTarget(Map<String, String> target) {
    this.target = target;
    return this;
  }

  /**
   * @return each path in the bundle, with {@code /} at the end of a folder path, and the SHA-256 digest of its content
   */
  public Map<String, String> getFiles() {
    return files;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public BundleManifest setFiles(Map<String, String> files) {
    this.files = files;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    BundleManifestConverter.toJson(this, json);
    return json;
  }
}
