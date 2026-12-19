package dev.cloudeko.engine.provider.internal;

import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * Does the work of one section of {@code cloudeko.yaml}. The engine evaluates the keys of a resource, and the provider
 * creates, changes, reads and deletes what they describe. The engine keeps the attributes it returns in the state,
 * without the sensitive ones.
 */
public interface Provider {

  Future<TypeSchema> getSchema();

  /**
   * Plans the change of a resource.
   *
   * @param prior the attributes of the resource as it is, or {@code null} when it does not exist
   * @param keys the evaluated keys, without the keys that are not known before the apply
   * @param changedKeys the keys that changed since the last apply or are not known yet, and every key of a new resource
   */
  Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys);

  /**
   * Creates a resource, or brings it to its keys.
   *
   * @param prior the attributes of the resource before, or {@code null} when it is new
   * @return the attributes of the resource
   */
  Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys);

  /**
   * @return the attributes of the resource as it is now, or {@code null} when it no longer exists
   */
  Future<JsonObject> read(String address, JsonObject prior);

  Future<Void> delete(String address, JsonObject prior);
}
