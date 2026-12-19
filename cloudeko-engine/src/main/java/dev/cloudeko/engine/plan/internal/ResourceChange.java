package dev.cloudeko.engine.plan.internal;

import dev.cloudeko.engine.Change;
import io.vertx.core.json.JsonObject;

/**
 * A change of a plan, with what its apply needs beside it.
 *
 * @param prior the attributes of the resource as it is, with the sensitive ones, or {@code null} when it is created
 * @param isReplanned whether some of its keys were unknown at plan time, so that the apply plans it again once they are
 * known, and leaves it as it is when nothing changed
 */
public record ResourceChange(Change change, String section, JsonObject prior, boolean isReplanned) {
}
