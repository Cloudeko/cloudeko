module dev.cloudeko.engine {

  requires com.google.common;
  requires dev.cloudeko.engine.shaded.cel;
  requires transitive io.vertx.core;
  requires io.vertx.jsonschema;
  requires org.snakeyaml.engine;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.engine;
  exports dev.cloudeko.engine.config.internal to dev.cloudeko.engine.tests;
  exports dev.cloudeko.engine.config.impl to dev.cloudeko.engine.tests;
}
