package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.orchestrator.evaluation.ProjectValidator;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import io.vertx.core.Vertx;

interface ApplicationInternal extends Application {

  Vertx getVertx();

  OrchestratorOptions getOptions();

  Project getProject();

  ProjectValidator getValidator();

  Target getMachine();

  Future<Void> checkFolder(EnvironmentDefinition definition);
}
