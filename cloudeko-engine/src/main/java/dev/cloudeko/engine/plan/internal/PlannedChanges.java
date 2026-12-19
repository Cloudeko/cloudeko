package dev.cloudeko.engine.plan.internal;

import dev.cloudeko.engine.config.internal.Node;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * A plan, with what its apply needs.
 *
 * @param serial the serial of the state it was planned against
 * @param values the values file of the environment that it was planned with
 * @param changes the changes, in the order they apply
 * @param attributesByAddress the attributes of every resource as the plan knows them: as they are when the resource
 * does not change, and those that are known before the apply when it does
 */
public record PlannedChanges(long serial, Map<String, Node> values, List<ResourceChange> changes,
    Map<String, JsonObject> attributesByAddress) {
}
