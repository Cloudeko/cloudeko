module dev.cloudeko.model {

  requires transitive io.vertx.core;
  requires static io.vertx.codegen.api;

  exports dev.cloudeko.model;
  exports dev.cloudeko.model.annotation;
  exports dev.cloudeko.model.resource;
  exports dev.cloudeko.model.value;
}
