open module dev.cloudeko.publishing.tests {

  requires dev.cloudeko.publishing;
  requires io.vertx.core;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;

  provides dev.cloudeko.publishing.BundlePlugin with dev.cloudeko.publishing.tests.LoadedBundlePlugin;
}
