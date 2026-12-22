open module dev.cloudeko.orchestrator.tests {

  requires dev.cloudeko.orchestrator;
  requires dev.cloudeko.common;
  requires dev.cloudeko.yaml;
  requires dev.cloudeko.runtime.artifacts;
  requires dev.cloudeko.runtime.kms;
  requires dev.cloudeko.runtime.local;
  requires dev.cloudeko.runtime.supervisor;
  requires dev.cloudeko.common.testing;
  requires dev.cloudeko.runtime.testing;
  requires io.vertx.core;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;
  requires org.junit.jupiter.params;

  uses dev.cloudeko.runtime.ProviderFactory;

  provides io.vertx.junit5.VertxExtensionParameterProvider
      with dev.cloudeko.orchestrator.tests.OrchestratorDeployerParameterProvider,
      dev.cloudeko.orchestrator.tests.ProjectFilesParameterProvider;
}
