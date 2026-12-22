package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.json.JsonObject;
import java.util.Map;

public interface EvaluationContext {

  Section getSection(ResourceAddress address);

  ResourceState getState(ResourceAddress address);

  ResourceChange getChange(ResourceAddress address);

  Map<ResourceAddress, Location> findDependencies(Resource resource);

  JsonObject getAttributes(ResourceAddress address);

  void setAttributes(ResourceAddress address, JsonObject attributes);

  void setFingerprint(ResourceAddress address, String fingerprint);

  KeyEvaluation evaluate(Resource resource);

  void addChange(ResourceChange change);

  Future<Void> write(ResourceAddress address, ResourceState resource);

  Handler<Progress> getProgressHandler();
}
