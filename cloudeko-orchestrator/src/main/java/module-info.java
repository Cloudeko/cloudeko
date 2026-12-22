module dev.cloudeko.orchestrator {

  requires transitive dev.cloudeko.runtime;
  requires transitive dev.cloudeko.update;
  requires transitive dev.cloudeko.model;
  requires transitive dev.cloudeko.plan;
  requires dev.cloudeko.common;
  requires transitive io.vertx.core;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.orchestrator;
  exports dev.cloudeko.orchestrator.impl to dev.cloudeko.orchestrator.tests;
  exports dev.cloudeko.orchestrator.evaluation to dev.cloudeko.orchestrator.tests;
  exports dev.cloudeko.orchestrator.graph to dev.cloudeko.orchestrator.tests;
  exports dev.cloudeko.orchestrator.provider to dev.cloudeko.orchestrator.tests;
  exports dev.cloudeko.orchestrator.state to dev.cloudeko.orchestrator.tests;

  uses dev.cloudeko.runtime.ProviderFactory;
}
