package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.EnvironmentEvent;
import io.vertx.core.Handler;
import io.vertx.core.eventbus.MessageConsumer;
import io.vertx.core.json.JsonObject;
import io.vertx.core.streams.ReadStream;

/**
 * The events of an environment, from a local consumer of the address it publishes them to. Setting its handler to
 * {@code null} unregisters the consumer.
 */
final class EventStream implements ReadStream<EnvironmentEvent> {

  private final MessageConsumer<JsonObject> consumer;

  EventStream(MessageConsumer<JsonObject> consumer) {
    this.consumer = consumer;
  }

  @Override
  public EventStream handler(Handler<EnvironmentEvent> handler) {
    consumer.handler(handler == null ? null : message -> handler.handle(new EnvironmentEvent(message.body())));
    return this;
  }

  @Override
  public EventStream exceptionHandler(Handler<Throwable> handler) {
    consumer.exceptionHandler(handler);
    return this;
  }

  @Override
  public EventStream pause() {
    consumer.pause();
    return this;
  }

  @Override
  public EventStream resume() {
    consumer.resume();
    return this;
  }

  @Override
  public EventStream fetch(long amount) {
    consumer.fetch(amount);
    return this;
  }

  @Override
  public EventStream endHandler(Handler<Void> endHandler) {
    consumer.endHandler(endHandler);
    return this;
  }
}
