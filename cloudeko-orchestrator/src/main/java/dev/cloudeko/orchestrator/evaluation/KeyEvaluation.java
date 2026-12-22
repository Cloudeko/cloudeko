package dev.cloudeko.orchestrator.evaluation;

import io.vertx.core.json.JsonObject;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public record KeyEvaluation(Object keys, JsonObject shown, Set<String> unknownKeys, Map<String, String> digests,
    Map<String, Map<String, String>> contentDigests) {

  public Set<String> changedKeys(Map<String, String> priorDigests) {
    Set<String> changed = new LinkedHashSet<>(shown.fieldNames());
    if (priorDigests == null) {
      return changed;
    }
    changed.removeIf(key -> digests.containsKey(key) && digests.get(key).equals(priorDigests.get(key)));
    priorDigests.keySet().stream().filter(key -> !shown.containsKey(key)).forEach(changed::add);
    return changed;
  }
}
