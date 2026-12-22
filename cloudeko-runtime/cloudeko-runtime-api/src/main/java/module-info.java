module dev.cloudeko.runtime {

  requires transitive io.vertx.core;
  requires transitive dev.cloudeko.common;
  requires transitive dev.cloudeko.model;
  requires transitive dev.cloudeko.plan;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.runtime;
  exports dev.cloudeko.runtime.workload;
}
