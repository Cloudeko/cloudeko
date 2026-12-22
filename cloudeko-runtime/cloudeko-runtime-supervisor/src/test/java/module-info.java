open module dev.cloudeko.runtime.supervisor.tests {

  requires com.google.protobuf;
  requires dev.cloudeko.supervisor.api;
  requires dev.cloudeko.common;
  requires dev.cloudeko.model;
  requires dev.cloudeko.runtime.supervisor;
  requires dev.cloudeko.runtime.testing;
  requires dev.cloudeko.common.testing;
  requires io.vertx.core;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;
  requires org.junit.jupiter.params;
}
