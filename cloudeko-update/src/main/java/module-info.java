/**
 * The update feed for a project. {@link dev.cloudeko.update.UpdateFeed} reads {@code feed.json}, checks its Ed25519
 * signature against the key in {@code updates}, and returns each {@link dev.cloudeko.update.Package} with its
 * {@link dev.cloudeko.update.PackageVersion} entries.
 */
module dev.cloudeko.update {

  requires transitive dev.cloudeko.common;
  requires transitive dev.cloudeko.model;
  requires transitive io.vertx.core;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.update;
  exports dev.cloudeko.update.impl to dev.cloudeko.update.tests;
}
