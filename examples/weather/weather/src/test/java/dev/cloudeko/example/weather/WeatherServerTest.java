package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;

import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WeatherServerTest {

  private static final JsonObject FORECAST = new JsonObject()
      .put("latitude", 50.08).put("longitude", 14.42)
      .put("current", new JsonObject().put("time", "2026-12-13T12:00").put("temperature_2m", 3.5)
          .put("wind_speed_10m", 12.0))
      .put("current_units", new JsonObject().put("temperature_2m", "°C").put("wind_speed_10m", "km/h"));

  private final Vertx vertx = Vertx.vertx();
  private final AtomicReference<String> upstreamUri = new AtomicReference<>();
  private int upstreamStatus = 200;
  private HttpClient client;
  private int port;

  @BeforeEach
  void startServer() throws IOException {
    HttpServer upstream = vertx.createHttpServer().requestHandler(request -> {
      upstreamUri.set(request.uri());
      request.response().setStatusCode(upstreamStatus).end(upstreamStatus == 200 ? FORECAST.encode() : "down");
    }).listen(0, "127.0.0.1").await();
    try (ServerSocket socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    client = vertx.createHttpClient();
    vertx.deployVerticle(new WeatherServer(port, "7", new Forecasts(client, "http://127.0.0.1:" + upstream
        .actualPort(), Units.METRIC))).await();
  }

  @AfterEach
  void closeVertx() {
    vertx.close().await();
  }

  @Test
  void reportsItsVersion() {
    Answer response = send(HttpMethod.GET, "/");

    assertThat(response.status()).isEqualTo(200);
    assertThat(new JsonObject(response.body()).getString("version")).isEqualTo("7");
  }

  @Test
  void reportsTheWeatherFromOpenMeteo() {
    Answer response = send(HttpMethod.GET, "/weather?latitude=50.08&longitude=14.42");

    assertThat(response.status()).isEqualTo(200);
    assertThat(new JsonObject(response.body())).isEqualTo(new JsonObject().put("latitude", 50.08).put("longitude", 14.42)
        .put("time", "2026-12-13T12:00")
        .put("temperature", new JsonObject().put("value", 3.5).put("unit", "°C"))
        .put("windSpeed", new JsonObject().put("value", 12.0).put("unit", "km/h"))
        .put("version", "7"));
    assertThat(upstreamUri.get()).isEqualTo("/v1/forecast?latitude=50.08&longitude=14.42"
        + "&current=temperature_2m,wind_speed_10m&temperature_unit=celsius&wind_speed_unit=kmh");
  }

  @Test
  void asksForThePlace() {
    Answer response = send(HttpMethod.GET, "/weather?latitude=50.08");

    assertThat(response.status()).isEqualTo(400);
    assertThat(response.body()).isEqualTo("Give the place as ?latitude=50.08&longitude=14.42.\n");
  }

  @Test
  void failsWhenOpenMeteoFails() {
    upstreamStatus = 500;

    Answer response = send(HttpMethod.GET, "/weather?latitude=50.08&longitude=14.42");

    assertThat(response.status()).isEqualTo(502);
    assertThat(response.body()).isEqualTo("Open-Meteo returned status 500: down\n");
  }

  @Test
  void isNotReadyOnRequest() {
    send(HttpMethod.POST, "/ready?value=false");

    assertThat(send(HttpMethod.GET, "/ready").status()).isEqualTo(503);
    assertThat(send(HttpMethod.GET, "/healthz").status()).isEqualTo(200);
  }

  @Test
  void answersAnotherPathWithNotFound() {
    assertThat(send(HttpMethod.GET, "/forecast").status()).isEqualTo(404);
  }

  private Answer send(HttpMethod method, String uri) {
    return client.request(method, port, "127.0.0.1", uri).compose(HttpClientRequest::send)
        .compose(response -> response.body().map(body -> new Answer(response.statusCode(), body.toString())))
        .await();
  }

  private record Answer(int status, String body) {
  }
}
