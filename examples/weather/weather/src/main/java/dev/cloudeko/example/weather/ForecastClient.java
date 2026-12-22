package dev.cloudeko.example.weather;

import com.google.protobuf.util.Timestamps;
import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.example.weather.v1.Measurement;
import io.vertx.core.Future;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.json.JsonObject;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

final class ForecastClient {

  private final HttpClient client;
  private final String upstream;
  private final UnitSystem units;
  private final Clock clock;

  ForecastClient(HttpClient client, String upstream, UnitSystem units, Clock clock) {
    this.client = client;
    this.upstream = upstream;
    this.units = units;
    this.clock = clock;
  }

  Future<Forecast> getCurrent(Place place) {
    String uri = upstream + "/v1/forecast?latitude=" + place.latitude().toPlainString() + "&longitude="
        + place.longitude().toPlainString() + "&current=temperature_2m,wind_speed_10m&temperature_unit="
        + units.getTemperature() + "&wind_speed_unit=" + units.getWindSpeed();
    Future<HttpClientResponse> response = client.request(new RequestOptions().setAbsoluteURI(uri)).compose(
        HttpClientRequest::send);
    return response.compose(HttpClientResponse::body).compose(body -> response.result().statusCode() == 200
        ? Future.succeededFuture(body.toJsonObject())
        : Future.failedFuture("Open-Meteo returned status " + response.result().statusCode() + ": " + body))
        .map(forecast -> {
          JsonObject current = forecast.getJsonObject("current");
          JsonObject currentUnits = forecast.getJsonObject("current_units");
          return Forecast.newBuilder()
              .setLatitude(place.latitude().doubleValue())
              .setLongitude(place.longitude().doubleValue())
              .setMeasureTime(Timestamps.fromMillis(LocalDateTime.parse(current.getString("time"))
                  .toInstant(ZoneOffset.UTC).toEpochMilli()))
              .setTemperature(Measurement.newBuilder().setValue(current.getDouble("temperature_2m"))
                  .setUnit(currentUnits.getString("temperature_2m")))
              .setWindSpeed(Measurement.newBuilder().setValue(current.getDouble("wind_speed_10m"))
                  .setUnit(currentUnits.getString("wind_speed_10m")))
              .setFetchTime(Timestamps.fromMillis(clock.millis()))
              .build();
        });
  }
}
