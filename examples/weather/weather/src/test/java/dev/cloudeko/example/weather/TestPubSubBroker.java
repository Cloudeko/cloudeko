package dev.cloudeko.example.weather;

import dev.cloudeko.pubsub.client.PubSubBroker;
import dev.cloudeko.pubsub.client.PubSubEvent;
import dev.cloudeko.pubsub.client.PubSubSubscription;
import dev.cloudeko.pubsub.client.SubscriptionOptions;
import io.vertx.core.Future;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

final class TestPubSubBroker implements PubSubBroker {

  private final Map<String, List<PubSubEvent>> eventsByTopic = new ConcurrentHashMap<>();
  private final List<TestPubSubSubscription> subscriptions = new CopyOnWriteArrayList<>();
  private final List<TestPubSubDelivery> deliveries = new CopyOnWriteArrayList<>();
  private volatile boolean isRunning = true;

  void stop() {
    isRunning = false;
  }

  List<PubSubEvent> getEvents(String topic) {
    return eventsByTopic.getOrDefault(topic, List.of());
  }

  List<TestPubSubSubscription> getSubscriptions() {
    return subscriptions;
  }

  List<TestPubSubDelivery> getDeliveries() {
    return deliveries;
  }

  @Override
  public String getName() {
    return "weather";
  }

  @Override
  public Future<String> publish(String topic, PubSubEvent event) {
    if (!isRunning) {
      return Future.failedFuture("The pub/sub service does not run.");
    }
    String id = UUID.randomUUID().toString();
    PubSubEvent published = new PubSubEvent(event).setId(id);
    eventsByTopic.computeIfAbsent(topic, _ -> new CopyOnWriteArrayList<>()).add(published);
    subscriptions.stream().filter(subscription -> subscription.getOptions().getTopic().equals(topic))
        .forEach(subscription -> {
          TestPubSubDelivery delivery = new TestPubSubDelivery(published);
          deliveries.add(delivery);
          subscription.deliver(delivery);
        });
    return Future.succeededFuture(id);
  }

  @Override
  public Future<PubSubSubscription> subscription(SubscriptionOptions options) {
    if (!isRunning) {
      return Future.failedFuture("The pub/sub service does not run.");
    }
    TestPubSubSubscription subscription = new TestPubSubSubscription(new SubscriptionOptions(options));
    subscriptions.add(subscription);
    return Future.succeededFuture(subscription);
  }

  @Override
  public Future<Boolean> deleteSubscription(String name) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Future<Void> close() {
    throw new UnsupportedOperationException();
  }
}
