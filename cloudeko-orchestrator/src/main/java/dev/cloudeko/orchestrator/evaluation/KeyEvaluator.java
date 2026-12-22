package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonObject;
import java.util.Map;

public interface KeyEvaluator {

  Target getTarget();

  boolean isCompatible(Resource resource);

  Map<ResourceAddress, Location> findDependencies(Resource resource);

  KeyEvaluation evaluate(Resource resource, Map<ResourceAddress, JsonObject> attributesByAddress);
}
