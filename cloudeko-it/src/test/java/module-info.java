open module dev.cloudeko.it {

  requires com.google.protobuf;
  requires dev.cloudeko.orchestrator;
  requires dev.cloudeko.publishing;
  requires dev.cloudeko.publishing.plugins;
  requires dev.cloudeko.runtime.artifacts;
  requires dev.cloudeko.runtime.kms;
  requires dev.cloudeko.runtime.local;
  requires dev.cloudeko.runtime.supervisor;
  requires dev.cloudeko.server;
  requires dev.cloudeko.yaml;
  requires dev.cloudeko.common.testing;
  requires io.vertx.core;
  requires io.vertx.testing.junit5;
  requires java.net.http;
  requires org.assertj.core;
  requires org.junit.jupiter.api;

  provides io.vertx.junit5.VertxExtensionParameterProvider with dev.cloudeko.it.OrchestratorDeployerParameterProvider;
}
