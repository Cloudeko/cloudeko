package dev.cloudeko.orchestrator.provider;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.Resource;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.LockRequest;
import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ResourcePlanner;
import dev.cloudeko.runtime.ResourceReader;
import dev.cloudeko.runtime.ResourceWriter;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Map;
import java.util.Set;

public interface Section extends ResourcePlanner<Object, JsonObject>, ResourceReader<JsonObject>,
    ResourceWriter<Object, JsonObject> {

  String SENSITIVE = "(sensitive)";

  Provider<?, ?, ?> getProvider();

  Set<String> getSensitive();

  Object specify(Resource resource, KeyReader reader);

  Future<String> fingerprint(Object specification);

  Future<ArtifactLock> lock(LockRequest<Object> request);

  Future<Map<String, String>> pack(PackRequest<Object, JsonObject> request);

  default JsonObject strip(JsonObject attributes) {
    JsonObject stripped = attributes.copy();
    getSensitive().forEach(stripped::remove);
    return stripped;
  }
}
