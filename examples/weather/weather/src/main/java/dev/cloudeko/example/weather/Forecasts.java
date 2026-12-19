package dev.cloudeko.example.weather;

import io.vertx.core.Future;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.json.JsonObject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * The current weather from the forecast API of Open-Meteo.
 */
final class Forecasts {

  private final HttpClient client;
  private final String upstream;
  private final Units units;

  Forecasts(HttpClient client, String upstream, Units units) {
    this.client = client;
    this.upstream = upstream;
    this.units = units;
  }

  /**
   * @param latitude the latitude of the place, in degrees
   * @param longitude the longitude of the place, in degrees
   * @return the time, temperature and wind speed of the place now, or a failure naming the status Open-Meteo returned
   */
  Future<JsonObject> getCurrent(String latitude, String longitude) {
    String uri = upstream + "/v1/forecast?latitude=" + encode(latitude) + "&longitude=" + encode(longitude)
        + "&current=temperature_2m,wind_speed_10m&temperature_unit=" + units.getTemperature() + "&wind_speed_unit="
        + units.getWindSpeed();
    return client.request(new RequestOptions().setAbsoluteURI(uri)).compose(HttpClientRequest::send)
        .compose(response -> response.body().compose(body -> response.statusCode() == 200
            ? Future.succeededFuture(body.toJsonObject())
            : Future.failedFuture("Open-Meteo returned status " + response.statusCode() + ": " + body)))
        .map(forecast -> {
          JsonObject current = forecast.getJsonObject("current");
          JsonObject currentUnits = forecast.getJsonObject("current_units");
          return new JsonObject().put("latitude", forecast.getValue("latitude"))
              .put("longitude", forecast.getValue("longitude")).put("time", current.getString("time"))
              .put("temperature", new JsonObject().put("value", current.getValue("temperature_2m"))
                  .put("unit", currentUnits.getString("temperature_2m")))
              .put("windSpeed", new JsonObject().put("value", current.getValue("wind_speed_10m"))
                  .put("unit", currentUnits.getString("wind_speed_10m")));
        });
  }

  private String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
