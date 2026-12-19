package dev.cloudeko.engine.provider.internal;

import dev.cloudeko.engine.ChangeAction;
import io.vertx.core.json.JsonObject;

/**
 * What a provider plans for one resource.
 *
 * @param action {@code CREATE} when the resource does not exist, otherwise {@code null} when nothing changes,
 * {@code UPDATE} or {@code REPLACE}
 * @param attributes the attributes known before the apply, such as a folder or a port: all of them when nothing
 * changes, and none when no attribute is known yet
 */
public record PlannedChange(ChangeAction action, JsonObject attributes) {
}
