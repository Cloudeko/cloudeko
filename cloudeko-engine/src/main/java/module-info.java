module dev.cloudeko.engine {

  requires com.google.common;
  requires dev.cloudeko.artifacts.api;
  requires dev.cloudeko.engine.shaded.cel;
  requires dev.cloudeko.kms.api;
  requires dev.cloudeko.supervisor.api;
  requires transitive io.vertx.core;
  requires io.vertx.grpc.client;
  requires io.vertx.grpc.common;
  requires io.vertx.jsonschema;
  requires org.snakeyaml.engine;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.engine;
  exports dev.cloudeko.engine.config.internal to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.config.impl to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.impl to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.plan.internal to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.plan.impl to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.provider.internal to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.provider.impl to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.store.internal to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.store.impl to dev.cloudeko.engine.tests;
}
