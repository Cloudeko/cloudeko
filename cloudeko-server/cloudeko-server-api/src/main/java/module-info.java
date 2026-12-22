/**
 * The protocol {@code cloudeko.v1.OrchestratorService}: its messages, and its Vert.x gRPC client and service stubs.
 */
module dev.cloudeko.server.api {
  requires transitive com.google.protobuf;
  requires transitive io.vertx.core;
  requires transitive io.vertx.grpc.common;
  requires com.google.protobuf.util;
  requires io.vertx.grpc.client;
  requires proto.google.common.protos;
  requires static io.vertx.grpc.server;
  requires static io.vertx.grpc.transcoding;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.server.api.v1;
}
