package dev.cloudeko.engine.plan.impl;

import io.vertx.core.json.JsonObject;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The keys of a resource as far as they are known.
 *
 * @param keys the known keys
 * @param shown every key as a plan shows it: sensitive values masked, and unknown keys as {@code (known after apply)}
 * @param unknownKeys the keys that refer to an attribute known only after an apply
 * @param digests the HMAC-SHA256 of each known key, under the key of the data folder
 */
record EvaluatedKeys(JsonObject keys, JsonObject shown, Set<String> unknownKeys, Map<String, String> digests) {

  /**
   * Returns the keys whose digest differs from the state's, the unknown keys, and the keys that are gone.
   *
   * @param priorDigests the digests in the state, or {@code null} for a new resource, whose every key changed
   */
  Set<String> changedKeys(Map<String, String> priorDigests) {
    Set<String> changed = new LinkedHashSet<>(shown.fieldNames());
    if (priorDigests == null) {
      return changed;
    }
    changed.removeIf(key -> digests.containsKey(key) && digests.get(key).equals(priorDigests.get(key)));
    priorDigests.keySet().stream().filter(key -> !shown.containsKey(key)).forEach(changed::add);
    return changed;
  }
}
