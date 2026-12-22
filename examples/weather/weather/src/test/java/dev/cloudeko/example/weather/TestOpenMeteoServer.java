package dev.cloudeko.example.weather;

import com.google.protobuf.Timestamp;
import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.example.weather.v1.Measurement;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonObject;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class TestOpenMeteoServer {

  static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

  static final JsonObject FORECAST = new JsonObject()
      .put("latitude", 50.1).put("longitude", 14.4)
      .put("current", new JsonObject().put("time", "2026-12-13T12:00").put("temperature_2m", 3.5)
          .put("wind_speed_10m", 12.0))
      .put("current_units", new JsonObject().put("temperature_2m", "\u00b0C").put("wind_speed_10m", "km/h"));

  static final Forecast CURRENT = Forecast.newBuilder().setLatitude(50.08).setLongitude(14.42)
      .setMeasureTime(Timestamp.newBuilder().setSeconds(Instant.parse("2026-12-13T12:00:00Z").getEpochSecond()))
      .setTemperature(Measurement.newBuilder().setValue(3.5).setUnit("\u00b0C"))
      .setWindSpeed(Measurement.newBuilder().setValue(12.0).setUnit("km/h"))
      .setFetchTime(Timestamp.newBuilder().setSeconds(NOW.getEpochSecond()))
      .build();

  private final HttpServer server;
  private final List<String> uris = new CopyOnWriteArrayList<>();
  private volatile int status = 200;

  TestOpenMeteoServer(Vertx vertx) {
    server = vertx.createHttpServer().requestHandler(this::respond);
  }

  Future<HttpServer> listen() {
    return server.listen(0, "127.0.0.1");
  }

  String getUrl() {
    return "http://127.0.0.1:" + server.actualPort();
  }

  List<String> getUris() {
    return uris;
  }

  void setStatus(int status) {
    this.status = status;
  }

  private void respond(HttpServerRequest request) {
    uris.add(request.uri());
    request.response().setStatusCode(status).end(status == 200 ? FORECAST.encode() : "down");
  }
}
