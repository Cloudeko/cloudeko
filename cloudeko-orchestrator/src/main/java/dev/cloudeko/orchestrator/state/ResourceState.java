package dev.cloudeko.orchestrator.state;

import io.vertx.core.json.JsonObject;
import java.util.Map;

public record ResourceState(String section, Map<String, String> keyDigests, JsonObject shown,
    JsonObject attributes) {
}
