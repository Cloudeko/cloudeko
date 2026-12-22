package dev.cloudeko.example.weather;

import dev.cloudeko.pubsub.client.PubSubBroker;
import dev.cloudeko.pubsub.client.PubSubSubscription;
import dev.cloudeko.pubsub.client.SubscriptionOptions;
import io.vertx.core.Future;
import io.vertx.core.VerticleBase;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.grpc.server.GrpcServer;

final class WeatherServer extends VerticleBase {

  static final String SUBSCRIPTION = "weather";

  private final int port;
  private final String version;
  private final ForecastCache forecasts;
  private final PubSubBroker broker;
  private GrpcServer grpcServer;
  private boolean isReady = true;

  WeatherServer(int port, String version, ForecastCache forecasts, PubSubBroker broker) {
    this.port = port;
    this.version = version;
    this.forecasts = forecasts;
    this.broker = broker;
  }

  @Override
  public Future<?> start() {
    StreamForecastsHandler streamForecasts = new StreamForecastsHandler(version);
    grpcServer = GrpcServer.server(vertx).addService(new WeatherGrpcService(new GetForecastHandler(forecasts,
        version), streamForecasts));
    Future<PubSubSubscription> subscription = broker.subscription(new SubscriptionOptions().setName(SUBSCRIPTION)
        .setTopic(ForecastCache.TOPIC));
    return subscription.compose(events -> {
      events.exceptionHandler(failure -> System.err.println("Weather stops streaming the forecasts of topic '"
          + ForecastCache.TOPIC + "': " + failure.getMessage())).handler(streamForecasts::send);
      return vertx.createHttpServer().requestHandler(this::respond).listen(port);
    });
  }

  private void respond(HttpServerRequest request) {
    long start = System.nanoTime();
    if (!request.path().equals("/healthz") && !request.path().equals("/ready")) {
      request.response().endHandler(_ -> System.out.println(request.method() + " " + request.uri() + " "
          + request.response().getStatusCode() + " " + (System.nanoTime() - start) / 1_000_000 + " ms"));
    }
    String contentType = request.getHeader(HttpHeaders.CONTENT_TYPE);
    if (contentType != null && contentType.startsWith("application/grpc")) {
      grpcServer.handle(request);
      return;
    }
    switch (request.path()) {
      case "/healthz" -> sendText(request, 200, "ok");
      case "/ready" -> respondToReady(request);
      default -> sendText(request, 404, "No such path: " + request.path());
    }
  }

  private void respondToReady(HttpServerRequest request) {
    if (request.method() == HttpMethod.POST) {
      isReady = Boolean.parseBoolean(request.getParam("value"));
      System.out.println("Weather " + version + " is " + (isReady ? "ready." : "not ready."));
    }
    sendText(request, isReady ? 200 : 503, isReady ? "ready" : "not ready");
  }

  private void sendText(HttpServerRequest request, int status, String body) {
    request.response().setStatusCode(status).putHeader("content-type", "text/plain").end(body + "\n");
  }
}
