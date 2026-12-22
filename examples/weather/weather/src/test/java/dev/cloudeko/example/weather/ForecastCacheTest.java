package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.pubsub.client.PubSubEvent;
import dev.cloudeko.state.client.SetOptions;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.threeten.extra.MutableClock;

class ForecastCacheTest {

  private static final Place PRAGUE = new Place(50.08, 14.42);
  private static final Place REYKJAVIK = new Place(64.15, -21.94);

  private final Vertx vertx = Vertx.vertx();
  private final MutableClock clock = MutableClock.of(TestOpenMeteoServer.NOW, ZoneOffset.UTC);
  private final TestStateStore store = new TestStateStore(clock);
  private final TestPubSubBroker broker = new TestPubSubBroker();
  private final TestOpenMeteoServer openMeteo = new TestOpenMeteoServer(vertx);
  private ForecastCache cache;

  @BeforeEach
  void startOpenMeteo() throws TimeoutException {
    openMeteo.listen().await(5, TimeUnit.SECONDS);
    cache = new ForecastCache(new ForecastClient(vertx.createHttpClient(), openMeteo.getUrl(), UnitSystem.METRIC,
        clock), store, broker);
  }

  @AfterEach
  void closeVertx() throws TimeoutException {
    vertx.close().await(5, TimeUnit.SECONDS);
  }

  private Forecast getForecast(Place place) throws TimeoutException {
    return cache.getForecast(place).await(5, TimeUnit.SECONDS);
  }

  @Nested
  class Cache {

    @Test
    void fetchesAForecastItDoesNotKeep() throws TimeoutException {
      Forecast forecast = getForecast(PRAGUE);

      assertThat(forecast).isEqualTo(TestOpenMeteoServer.CURRENT);
      assertThat(openMeteo.getUris()).containsExactly("/v1/forecast?latitude=50.08&longitude=14.42"
          + "&current=temperature_2m,wind_speed_10m&temperature_unit=celsius&wind_speed_unit=kmh");
    }

    @Test
    void namesThePlaceOfTheRequestAndNotTheGridPointOfOpenMeteo() throws TimeoutException {
      Forecast forecast = getForecast(new Place(50.080, 14.4200));

      assertThat(forecast.getLatitude()).isEqualTo(50.08);
      assertThat(forecast.getLongitude()).isEqualTo(14.42);
    }

    @Test
    void keepsTheForecastUnderThePlaceForTenMinutes() throws TimeoutException {
      getForecast(PRAGUE);

      assertThat(store.getEntryByKey()).containsOnlyKeys("50.08/14.42");
      assertThat(store.getEntryByKey().get("50.08/14.42").getValue()).isEqualTo(new JsonObject()
          .put("latitude", 50.08).put("longitude", 14.42).put("measureTime", "2026-12-13T12:00:00Z")
          .put("temperature", new JsonObject().put("value", 3.5).put("unit", "\u00b0C"))
          .put("windSpeed", new JsonObject().put("value", 12.0).put("unit", "km/h"))
          .put("fetchTime", "2026-12-21T12:00:00Z"));
      assertThat(store.getEntryByKey().get("50.08/14.42").getExpireTime()).isEqualTo(Instant.parse(
          "2026-12-21T12:10:00Z"));
    }

    @Test
    void servesASecondRequestFromTheStore() throws TimeoutException {
      getForecast(PRAGUE);
      clock.add(Duration.ofMinutes(3));

      Forecast forecast = getForecast(new Place(50.080, 14.420));

      assertThat(forecast).isEqualTo(TestOpenMeteoServer.CURRENT.toBuilder().setCached(true).build());
      assertThat(openMeteo.getUris()).hasSize(1);
    }

    @Test
    void servesFromTheStoreJustBeforeTenMinutes() throws TimeoutException {
      getForecast(PRAGUE);
      clock.add(Duration.ofMinutes(10).minusMillis(1));

      Forecast forecast = getForecast(PRAGUE);

      assertThat(forecast.getCached()).isTrue();
      assertThat(openMeteo.getUris()).hasSize(1);
    }

    @Test
    void fetchesAgainAfterTenMinutes() throws TimeoutException {
      getForecast(PRAGUE);
      clock.add(Duration.ofMinutes(10));

      Forecast forecast = getForecast(PRAGUE);

      assertThat(forecast.getCached()).isFalse();
      assertThat(forecast.getFetchTime().getSeconds()).isEqualTo(Instant.parse("2026-12-21T12:10:00Z")
          .getEpochSecond());
      assertThat(openMeteo.getUris()).hasSize(2);
    }

    @Test
    void keepsEachPlaceApart() throws TimeoutException {
      getForecast(PRAGUE);

      Forecast forecast = getForecast(REYKJAVIK);

      assertThat(forecast.getCached()).isFalse();
      assertThat(forecast.getLatitude()).isEqualTo(64.15);
      assertThat(store.getEntryByKey()).containsOnlyKeys("50.08/14.42", "64.15/-21.94");
      assertThat(openMeteo.getUris()).hasSize(2);
    }

    @Test
    void fetchesFromOpenMeteoWhenTheStoreFails() throws TimeoutException {
      store.stop();

      Forecast first = getForecast(PRAGUE);
      Forecast second = getForecast(PRAGUE);

      assertThat(first).isEqualTo(TestOpenMeteoServer.CURRENT);
      assertThat(second.getCached()).isFalse();
      assertThat(openMeteo.getUris()).hasSize(2);
      assertThat(broker.getEvents("forecasts")).hasSize(2);
    }

    @Test
    void fetchesFromOpenMeteoWhenTheStoreKeepsSomethingElse() throws TimeoutException {
      store.set("50.08/14.42", new JsonObject().put("temperature", "warm"), new SetOptions().setTtl(60_000L))
          .await(5, TimeUnit.SECONDS);

      Forecast forecast = getForecast(PRAGUE);

      assertThat(forecast).isEqualTo(TestOpenMeteoServer.CURRENT);
      assertThat(openMeteo.getUris()).hasSize(1);
    }

    @Test
    void keepsNothingWhenOpenMeteoFails() {
      openMeteo.setStatus(500);

      assertThatThrownBy(() -> getForecast(PRAGUE)).hasMessage("Open-Meteo returned status 500: down");
      assertThat(store.getEntryByKey()).isEmpty();
      assertThat(broker.getEvents("forecasts")).isEmpty();
    }
  }

  @Nested
  class Events {

    @Test
    void publishesAForecastFromOpenMeteo() throws TimeoutException {
      getForecast(PRAGUE);

      assertThat(broker.getEvents("forecasts")).singleElement().satisfies(event -> {
        assertThat(event.getType()).isEqualTo("dev.cloudeko.example.weather.forecast.fetched");
        assertThat(event.getSubject()).isEqualTo("50.08/14.42");
        assertThat(event.getDataContentType()).isEqualTo("application/protobuf");
        assertThat(Forecast.parseFrom(event.getData().getBytes())).isEqualTo(TestOpenMeteoServer.CURRENT);
      });
    }

    @Test
    void publishesNothingForAForecastFromTheStore() throws TimeoutException {
      getForecast(PRAGUE);

      getForecast(PRAGUE);

      assertThat(broker.getEvents("forecasts")).hasSize(1);
    }

    @Test
    void publishesEachFetchOfEachPlace() throws TimeoutException {
      getForecast(PRAGUE);
      getForecast(REYKJAVIK);
      clock.add(Duration.ofMinutes(10));

      getForecast(PRAGUE);

      assertThat(broker.getEvents("forecasts")).extracting(PubSubEvent::getSubject).containsExactly("50.08/14.42",
          "64.15/-21.94", "50.08/14.42");
    }

    @Test
    void returnsAndKeepsTheForecastWhenTheBrokerFails() throws TimeoutException {
      broker.stop();

      Forecast forecast = getForecast(PRAGUE);

      assertThat(forecast).isEqualTo(TestOpenMeteoServer.CURRENT);
      assertThat(store.getEntryByKey()).containsOnlyKeys("50.08/14.42");
      assertThat(broker.getEvents("forecasts")).isEmpty();
    }
  }
}
