package dev.cloudeko.example.weather;

import dev.cloudeko.pubsub.client.PubSubDelivery;
import dev.cloudeko.pubsub.client.PubSubSubscription;
import dev.cloudeko.pubsub.client.SubscriptionOptions;
import io.vertx.core.Context;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;

final class TestPubSubSubscription implements PubSubSubscription {

  private final SubscriptionOptions options;
  private volatile Context context;
  private volatile Handler<PubSubDelivery> handler;

  TestPubSubSubscription(SubscriptionOptions options) {
    this.options = options;
  }

  SubscriptionOptions getOptions() {
    return options;
  }

  void deliver(PubSubDelivery delivery) {
    Handler<PubSubDelivery> current = handler;
    if (current != null) {
      context.runOnContext(_ -> current.handle(delivery));
    }
  }

  @Override
  public PubSubSubscription handler(Handler<PubSubDelivery> handler) {
    context = Vertx.currentContext();
    this.handler = handler;
    return this;
  }

  @Override
  public PubSubSubscription exceptionHandler(Handler<Throwable> handler) {
    return this;
  }

  @Override
  public PubSubSubscription endHandler(Handler<Void> handler) {
    return this;
  }

  @Override
  public PubSubSubscription pause() {
    return this;
  }

  @Override
  public PubSubSubscription resume() {
    return this;
  }

  @Override
  public PubSubSubscription fetch(long amount) {
    return this;
  }

  @Override
  public Future<Void> close() {
    handler = null;
    return Future.succeededFuture();
  }
}
