open module dev.cloudeko.runtime.testing {

  requires transitive dev.cloudeko.runtime;
  requires io.vertx.testing.junit5;
  requires org.assertj.core;
  requires org.junit.jupiter.api;

  exports dev.cloudeko.runtime.testing.fake;
}
