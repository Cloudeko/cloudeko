package dev.cloudeko.example.weather;

import dev.cloudeko.pubsub.client.PubSubDelivery;
import dev.cloudeko.pubsub.client.PubSubEvent;
import io.vertx.core.Future;
import io.vertx.core.Promise;

final class TestPubSubDelivery implements PubSubDelivery {

  private final PubSubEvent event;
  private final Promise<Void> acknowledgment = Promise.promise();

  TestPubSubDelivery(PubSubEvent event) {
    this.event = event;
  }

  Future<Void> getAcknowledgment() {
    return acknowledgment.future();
  }

  @Override
  public int getAttempt() {
    return 1;
  }

  @Override
  public PubSubEvent getEvent() {
    return event;
  }

  @Override
  public Future<Void> acknowledge() {
    acknowledgment.tryComplete();
    return Future.succeededFuture();
  }

  @Override
  public Future<Void> acknowledgeWithin(long deadline) {
    throw new UnsupportedOperationException();
  }
}
