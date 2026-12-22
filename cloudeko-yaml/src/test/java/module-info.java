open module dev.cloudeko.yaml.tests {

  requires dev.cloudeko.yaml;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;
  requires org.junit.jupiter.params;

  provides io.vertx.junit5.VertxExtensionParameterProvider with dev.cloudeko.yaml.tests.ProjectFilesParameterProvider;
}
