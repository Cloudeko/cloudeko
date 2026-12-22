/**
 * The {@code cloudeko} command line over the orchestrator.
 */
module dev.cloudeko.cli {

  requires dev.cloudeko.orchestrator;
  requires dev.cloudeko.publishing;
  requires dev.cloudeko.server;
  requires dev.cloudeko.supervisor.api;
  requires dev.cloudeko.yaml;
  requires io.vertx.grpc.client;
  requires org.aesh.aesh;

  exports dev.cloudeko.cli to dev.cloudeko.dist;
}
