open module dev.cloudeko.engine.tests {

  requires com.google.protobuf;
  requires dev.cloudeko.artifacts;
  requires dev.cloudeko.artifacts.api;
  requires dev.cloudeko.engine;
  requires dev.cloudeko.kms;
  requires dev.cloudeko.kms.api;
  requires dev.cloudeko.supervisor;
  requires dev.cloudeko.supervisor.api;
  requires io.vertx.core;
  requires io.vertx.grpc.client;
  requires io.vertx.jsonschema;
  requires org.snakeyaml.engine;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;
  requires org.junit.jupiter.params;
}
