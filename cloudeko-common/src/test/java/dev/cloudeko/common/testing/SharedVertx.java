package dev.cloudeko.common.testing;

import io.vertx.core.Vertx;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

public final class SharedVertx implements AutoCloseable {

  public static final String KEY = "cloudeko.vertx";

  private final Vertx vertx = Vertx.vertx();

  public Vertx get() {
    return vertx;
  }

  @Override
  public void close() throws TimeoutException {
    vertx.close().await(Duration.ofSeconds(60));
  }
}
