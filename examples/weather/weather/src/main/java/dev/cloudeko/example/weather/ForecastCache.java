package dev.cloudeko.example.weather;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.util.JsonFormat;
import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.pubsub.client.PubSubBroker;
import dev.cloudeko.pubsub.client.PubSubEvent;
import dev.cloudeko.state.client.SetOptions;
import dev.cloudeko.state.client.StateEntry;
import dev.cloudeko.state.client.StateStore;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import java.time.Duration;

final class ForecastCache {

  static final Duration TIME_TO_LIVE = Duration.ofMinutes(10);
  static final String TOPIC = "forecasts";
  static final String EVENT_TYPE = "dev.cloudeko.example.weather.forecast.fetched";
  static final String CONTENT_TYPE = "application/protobuf";

  private final ForecastClient client;
  private final StateStore store;
  private final PubSubBroker broker;

  ForecastCache(ForecastClient client, StateStore store, PubSubBroker broker) {
    this.client = client;
    this.store = store;
    this.broker = broker;
  }

  Future<Forecast> getForecast(Place place) {
    Future<Forecast> kept = store.get(place.toKey()).map(entry -> entry == null ? null : readForecast(entry))
        .onFailure(failure -> System.err.println("Weather cannot read the forecast of '" + place.toKey()
            + "' from store '" + store.getName() + "': " + failure.getMessage()));
    Future<Forecast> current = kept.otherwiseEmpty().compose(forecast -> forecast == null
        ? client.getCurrent(place)
        : Future.succeededFuture(forecast));
    return current.compose(forecast -> forecast.getCached()
        ? Future.succeededFuture(forecast)
        : keepForecast(place.toKey(), forecast));
  }

  private Forecast readForecast(StateEntry entry) {
    Forecast.Builder forecast = Forecast.newBuilder();
    try {
      JsonFormat.parser().merge(((JsonObject) entry.getValue()).encode(), forecast);
    } catch (InvalidProtocolBufferException e) {
      throw new IllegalStateException("The entry is not a forecast: " + e.getMessage(), e);
    }
    return forecast.setCached(true).build();
  }

  private Future<Forecast> keepForecast(String key, Forecast forecast) {
    JsonObject value;
    try {
      value = new JsonObject(JsonFormat.printer().print(forecast));
    } catch (InvalidProtocolBufferException e) {
      throw new IllegalStateException("The forecast cannot be written as JSON: " + e.getMessage(), e);
    }
    Future<StateEntry> entry = store.set(key, value, new SetOptions().setTtl(TIME_TO_LIVE.toMillis())).onFailure(
        failure -> System.err.println("Weather cannot keep the forecast of '" + key + "' in store '"
            + store.getName() + "': " + failure.getMessage()));
    PubSubEvent event = new PubSubEvent().setType(EVENT_TYPE).setSubject(key).setDataContentType(CONTENT_TYPE)
        .setData(Buffer.buffer(forecast.toByteArray()));
    Future<String> publication = broker.publish(TOPIC, event).onFailure(failure -> System.err.println(
        "Weather cannot publish the forecast of '" + key + "' to topic '" + TOPIC + "': " + failure.getMessage()));
    return Future.join(entry, publication).transform(_ -> Future.succeededFuture(forecast));
  }
}
