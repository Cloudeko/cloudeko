/**
 * A plan as data: the change to each resource, and the state serial it was made at.
 */
module dev.cloudeko.plan {

  requires transitive dev.cloudeko.model;
  requires transitive io.vertx.core;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.plan;
}
