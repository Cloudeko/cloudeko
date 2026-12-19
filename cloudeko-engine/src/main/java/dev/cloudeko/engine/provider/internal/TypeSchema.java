package dev.cloudeko.engine.provider.internal;

import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * The schemas of a section: what {@code cloudeko.yaml} writes for each of its resources, and what an expression reads
 * of one.
 *
 * @param keys the JSON Schema of a resource's keys
 * @param attributes the JSON Schema of a resource's attributes: an object whose properties are the attributes
 * @param sensitive the attributes that are never printed or stored
 */
public record TypeSchema(String section, JsonObject keys, JsonObject attributes, Set<String> sensitive) {

  /**
   * What a plan shows in place of a sensitive value.
   */
  public static final String SENSITIVE = "(sensitive)";

  /**
   * Returns a copy of the attributes with each sensitive one shown as {@value #SENSITIVE}.
   */
  public JsonObject mask(JsonObject attributes) {
    JsonObject masked = attributes.copy();
    sensitive.stream().filter(masked::containsKey).forEach(name -> masked.put(name, SENSITIVE));
    return masked;
  }

  /**
   * Returns a copy of the attributes without the sensitive ones, to store.
   */
  public JsonObject strip(JsonObject attributes) {
    JsonObject stripped = attributes.copy();
    sensitive.forEach(stripped::remove);
    return stripped;
  }
}
