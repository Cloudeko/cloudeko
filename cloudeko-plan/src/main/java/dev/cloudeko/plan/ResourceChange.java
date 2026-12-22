package dev.cloudeko.plan;

import dev.cloudeko.model.ResourceAddress;
import io.vertx.codegen.annotations.DataObject;
import io.vertx.codegen.json.annotations.JsonGen;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The change that a plan makes to one resource. Every sensitive value in it is {@code (sensitive)}, and every key that
 * is known only after an earlier change applies is {@code (known after apply)}.
 */
@DataObject
@JsonGen(publicConverter = false)
public class ResourceChange {

  private ChangeAction action;
  private ResourceAddress address;
  private List<String> reasons;
  private JsonObject before;
  private JsonObject after;
  private Set<String> unknownKeys = Set.of();
  private Map<String, String> keyDigests = Map.of();

  public ResourceChange() {
  }

  public ResourceChange(JsonObject json) {
    ResourceChangeConverter.fromJson(json, this);
  }

  public ChangeAction getAction() {
    return action;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setAction(ChangeAction action) {
    this.action = action;
    return this;
  }

  /**
   * @return the resource, such as {@code workloads.weather}
   */
  public ResourceAddress getAddress() {
    return address;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the keys that cause it, the addresses of the resources it reads whose digest changed, the addresses of the
   * replaced dependencies when it restarts, or none when it creates or deletes. A key that changed only because a
   * resource it reads has a new digest is named by that resource.
   */
  public List<String> getReasons() {
    return reasons;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setReasons(List<String> reasons) {
    this.reasons = reasons;
    return this;
  }

  /**
   * @return the keys before the change, as the last apply wrote them, and the digest before the change of each
   * resource in the reasons, or {@code null} when it creates the resource
   */
  public JsonObject getBefore() {
    return before;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setBefore(JsonObject before) {
    this.before = before;
    return this;
  }

  /**
   * @return the keys after the change, and the new digest of each resource in the reasons, or {@code null} when it
   * deletes the resource
   */
  public JsonObject getAfter() {
    return after;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setAfter(JsonObject after) {
    this.after = after;
    return this;
  }

  /**
   * @return the keys known only after an earlier change applies, which the apply plans again
   */
  public Set<String> getUnknownKeys() {
    return unknownKeys;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setUnknownKeys(Set<String> unknownKeys) {
    this.unknownKeys = unknownKeys;
    return this;
  }

  /**
   * @return the HMAC-SHA256 for each known key, such as {@code hmac-sha256:4be1...}, which the apply compares with the
   * project
   */
  public Map<String, String> getKeyDigests() {
    return keyDigests;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ResourceChange setKeyDigests(Map<String, String> keyDigests) {
    this.keyDigests = keyDigests;
    return this;
  }

  public JsonObject toJson() {
    JsonObject json = new JsonObject();
    ResourceChangeConverter.toJson(this, json);
    return json;
  }
}
