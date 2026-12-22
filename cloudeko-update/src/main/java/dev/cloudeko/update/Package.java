package dev.cloudeko.update;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * A package in the update feed: its versions, newest first as the feed lists them, and the version installed in an
 * environment.
 */
@DataObject
@JsonGen(publicConverter = false)
public class Package {

  private String name;
  private String installed;
  private List<PackageVersion> versions = List.of();

  public Package() {
  }

  public Package(JsonObject json) {
    PackageConverter.fromJson(json, this);
  }

  public String getName() {
    return name;
  }

  public Package setName(String name) {
    this.name = name;
    return this;
  }

  /**
   * @return the version installed in the environment, or {@code null} when none was installed from the feed
   */
  public String getInstalled() {
    return installed;
  }

  public Package setInstalled(String installed) {
    this.installed = installed;
    return this;
  }

  public List<PackageVersion> getVersions() {
    return versions;
  }

  public Package setVersions(List<PackageVersion> versions) {
    this.versions = versions;
    return this;
  }

  /**
   * Finds a version by its name.
   *
   * @return the version, or {@code null} when the feed does not list it
   */
  public PackageVersion findVersion(String version) {
    return versions.stream().filter(listed -> listed.getVersion().equals(version)).findFirst().orElse(null);
  }

  /**
   * Finds the versions newer than the installed one, which are the versions the feed lists before it.
   *
   * @return the newer versions, newest first, or every version when none was installed from the feed or the feed does
   * not list the installed one
   */
  public List<PackageVersion> findNewerVersions() {
    return versions.stream().takeWhile(listed -> !listed.getVersion().equals(installed)).toList();
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    PackageConverter.toJson(this, json);
    return json;
  }
}
