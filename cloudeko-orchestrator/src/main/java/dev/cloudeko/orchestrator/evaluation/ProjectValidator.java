package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.plan.Target;
import io.vertx.core.Future;

public interface ProjectValidator {

  Future<Void> validate(Target target);
}
