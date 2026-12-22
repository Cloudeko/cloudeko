package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import io.vertx.core.Future;
import java.util.Map;

interface EnvironmentInternal extends Environment {

  Future<Map<ResourceAddress, String>> fingerprints();

  OperationProgress progress();
}
