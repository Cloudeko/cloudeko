open module dev.cloudeko.common.testing {

  requires transitive dev.cloudeko.artifacts.api;
  requires transitive dev.cloudeko.common;
  requires transitive dev.cloudeko.kms.api;
  requires transitive dev.cloudeko.supervisor.api;
  requires transitive io.vertx.testing.junit5;
  requires transitive org.junit.jupiter.api;
  requires dev.cloudeko.artifacts;
  requires dev.cloudeko.kms;
  requires dev.cloudeko.supervisor;
  requires io.vertx.grpc.client;
  requires org.assertj.core;
  requires org.junit.jupiter.params;

  exports dev.cloudeko.common.testing;

  provides io.vertx.junit5.VertxExtensionParameterProvider with dev.cloudeko.common.testing.ServiceDeploymentParameterProvider,
      dev.cloudeko.common.testing.ProjectFolderParameterProvider;
}
