package dev.cloudeko.engine.store.internal;

import io.vertx.core.json.JsonObject;
import java.util.Map;

/**
 * What the state keeps of one resource.
 *
 * @param keyDigests the HMAC-SHA256 of each evaluated key under the key of the data folder, such as
 * {@code hmac-sha256:4be1…}
 * @param attributes its attributes, without the sensitive ones
 */
public record ResourceState(String section, Map<String, String> keyDigests, JsonObject attributes) {
}
