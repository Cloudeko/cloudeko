open module dev.cloudeko.runtime.kms.tests {

  requires com.google.protobuf;
  requires dev.cloudeko.kms.api;
  requires dev.cloudeko.common;
  requires dev.cloudeko.model;
  requires dev.cloudeko.runtime.kms;
  requires dev.cloudeko.runtime.testing;
  requires dev.cloudeko.common.testing;
  requires io.vertx.core;
  requires io.vertx.grpc.client;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;
}
