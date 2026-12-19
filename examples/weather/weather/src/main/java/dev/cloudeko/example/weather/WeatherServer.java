package dev.cloudeko.example.weather;

import io.vertx.core.Future;
import io.vertx.core.VerticleBase;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonObject;

/**
 * The HTTP API of the service:
 *
 * <ul>
 * <li>{@code GET /}: the version and process ID of this instance</li>
 * <li>{@code GET /weather?latitude=50.08&longitude=14.42}: the weather there now</li>
 * <li>{@code GET /healthz}: {@code 200} while the process runs, for the startup and liveness probes</li>
 * <li>{@code GET /ready}: {@code 200} when the instance is ready, else {@code 503}, for the readiness probe</li>
 * <li>{@code POST /ready?value=false}: makes the instance not ready, and {@code value=true} ready again</li>
 * <li>{@code POST /crash}: ends the process at once with exit code 1, as a crash does</li>
 * </ul>
 *
 * <p>
 * It writes a line to its standard output for each request it answers, except the probes on {@code /healthz} and
 * {@code /ready}, which come every few seconds: the method, the path, the status and how long it took.
 */
final class WeatherServer extends VerticleBase {

  private static final int CRASH_EXIT_CODE = 1;

  private final int port;
  private final String version;
  private final Forecasts forecasts;
  private boolean ready = true;

  WeatherServer(int port, String version, Forecasts forecasts) {
    this.port = port;
    this.version = version;
    this.forecasts = forecasts;
  }

  @Override
  public Future<?> start() {
    return vertx.createHttpServer().requestHandler(this::respond).listen(port);
  }

  private void respond(HttpServerRequest request) {
    long start = System.nanoTime();
    if (!request.path().equals("/healthz") && !request.path().equals("/ready")) {
      request.response().endHandler(_ -> System.out.println(request.method() + " " + request.uri() + " "
          + request.response().getStatusCode() + " " + (System.nanoTime() - start) / 1_000_000 + " ms"));
    }
    switch (request.path()) {
      case "/" -> sendJson(request, 200, new JsonObject().put("service", "weather").put("version", version)
          .put("pid", ProcessHandle.current().pid()).put("ready", ready));
      case "/healthz" -> sendText(request, 200, "ok");
      case "/ready" -> respondToReady(request);
      case "/crash" -> crash(request);
      case "/weather" -> sendWeather(request);
      default -> sendText(request, 404, "No such path: " + request.path());
    }
  }

  private void respondToReady(HttpServerRequest request) {
    if (request.method() == HttpMethod.POST) {
      ready = Boolean.parseBoolean(request.getParam("value"));
      System.out.println("Weather " + version + " is " + (ready ? "ready." : "not ready."));
    }
    sendText(request, ready ? 200 : 503, ready ? "ready" : "not ready");
  }

  private void crash(HttpServerRequest request) {
    if (request.method() != HttpMethod.POST) {
      sendText(request, 405, "Send a POST request to crash the process.");
      return;
    }
    System.out.println("Weather " + version + " crashes on request.");
    request.response().setStatusCode(200).end("crashing").onComplete(_ -> Runtime.getRuntime().halt(CRASH_EXIT_CODE));
  }

  private void sendWeather(HttpServerRequest request) {
    String latitude = request.getParam("latitude");
    String longitude = request.getParam("longitude");
    if (latitude == null || longitude == null) {
      sendText(request, 400, "Give the place as ?latitude=50.08&longitude=14.42.");
      return;
    }
    forecasts.getCurrent(latitude, longitude)
        .onSuccess(weather -> sendJson(request, 200, weather.put("version", version)))
        .onFailure(failure -> sendText(request, 502, failure.getMessage()));
  }

  private void sendJson(HttpServerRequest request, int status, JsonObject body) {
    request.response().setStatusCode(status).putHeader("content-type", "application/json")
        .end(body.encodePrettily() + "\n");
  }

  private void sendText(HttpServerRequest request, int status, String body) {
    request.response().setStatusCode(status).putHeader("content-type", "text/plain").end(body + "\n");
  }
}
