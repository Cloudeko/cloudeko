/**
 * The service {@code cloudeko.v1.OrchestratorService}, which lists, plans, installs, and rolls back the updates of
 * each environment of an application over gRPC and HTTP/JSON.
 */
module dev.cloudeko.server {
  requires dev.cloudeko.common;
  requires transitive dev.cloudeko.orchestrator;
  requires transitive dev.cloudeko.server.api;
  requires io.vertx.grpc.server;
  requires io.vertx.grpc.transcoding;

  exports dev.cloudeko.server;
}
