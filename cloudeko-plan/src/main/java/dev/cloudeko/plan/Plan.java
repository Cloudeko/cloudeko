package dev.cloudeko.plan;

import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.annotations.GenIgnore;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;

/**
 * The changes that bring one environment in line with its project, made at one state serial. Applying it fails once
 * the state has a newer serial.
 */
@DataObject
@JsonGen(publicConverter = false)
public class Plan {

  private long serial;
  private String environment;
  private Target target;
  private List<ResourceChange> changes = List.of();
  private List<PackageChange> packages = List.of();
  private boolean isDestroy;

  public Plan() {
  }

  public Plan(JsonObject json) {
    PlanConverter.fromJson(json, this);
  }

  /**
   * @return the state serial it was made at
   */
  public long getSerial() {
    return serial;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Plan setSerial(long serial) {
    this.serial = serial;
    return this;
  }

  public String getEnvironment() {
    return environment;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Plan setEnvironment(String environment) {
    this.environment = environment;
    return this;
  }

  /**
   * @return the target it was made for, including {@code env}
   */
  public Target getTarget() {
    return target;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Plan setTarget(Target target) {
    this.target = target;
    return this;
  }

  /**
   * @return the changes, in the order they apply
   */
  public List<ResourceChange> getChanges() {
    return changes;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Plan setChanges(List<ResourceChange> changes) {
    this.changes = changes;
    return this;
  }

  /**
   * @return the package versions it installs, which an apply stores in the state
   */
  public List<PackageChange> getPackages() {
    return packages;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Plan setPackages(List<PackageChange> packages) {
    this.packages = packages;
    return this;
  }

  /**
   * @return whether it destroys the environment: it deletes every resource, and then the environment's folder with its
   * state and its secrets
   */
  public boolean isDestroy() {
    return isDestroy;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public Plan setDestroy(boolean isDestroy) {
    this.isDestroy = isDestroy;
    return this;
  }

  @GenIgnore
  public boolean isEmpty() {
    return changes.isEmpty() && packages.isEmpty();
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    PlanConverter.toJson(this, json);
    return json;
  }
}
