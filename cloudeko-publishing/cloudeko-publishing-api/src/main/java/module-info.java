/**
 * The bundle pipeline: plugins that turn a project and the state of a live environment into a bundle.
 */
module dev.cloudeko.publishing {
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;
  requires transitive dev.cloudeko.orchestrator;
  requires transitive dev.cloudeko.common;

  exports dev.cloudeko.publishing;
  exports dev.cloudeko.publishing.impl to dev.cloudeko.publishing.tests;

  uses dev.cloudeko.publishing.BundlePlugin;
}
