package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.Target;
import io.vertx.core.json.JsonObject;

/**
 * A resource: an entry of a section that is not the engine's own, such as {@code workloads.weather}.
 *
 * @param keys its keys, without {@code compatible_with}
 * @param compatibleWith the targets it exists for, or {@code null} for every target
 */
public record Resource(String section, String name, Node keys, Selector compatibleWith, Location location) {

  /**
   * Returns {@code section.name}.
   */
  public String address() {
    return section + "." + name;
  }

  /**
   * Returns its keys as JSON, with every select replaced by its entry for the target.
   *
   * @throws ConfigException as {@link Node#resolve} does, naming the resource and the key
   */
  public JsonObject resolve(Target target) {
    return (JsonObject) keys.resolve(target, address()).toJson();
  }

  public boolean isCompatible(Target target) {
    return compatibleWith == null || compatibleWith.matches(target);
  }
}
