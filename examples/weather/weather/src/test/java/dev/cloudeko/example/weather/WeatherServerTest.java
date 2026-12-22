package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.cloudeko.example.weather.v1.Forecast;
import dev.cloudeko.example.weather.v1.GetForecastRequest;
import dev.cloudeko.example.weather.v1.StreamForecastsRequest;
import dev.cloudeko.example.weather.v1.WeatherServiceGrpcClient;
import dev.cloudeko.pubsub.client.PubSubEvent;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.net.SocketAddress;
import io.vertx.grpc.client.GrpcClient;
import io.vertx.grpc.client.GrpcClientRequest;
import io.vertx.grpc.common.GrpcStatus;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class WeatherServerTest {

  private static final GetForecastRequest PRAGUE = GetForecastRequest.newBuilder().setLatitude(50.08)
      .setLongitude(14.42).build();
  private static final GetForecastRequest REYKJAVIK = GetForecastRequest.newBuilder().setLatitude(64.15)
      .setLongitude(-21.94).build();
  private static final Forecast SENT = TestOpenMeteoServer.CURRENT.toBuilder().setServiceVersion("7")
      .setServiceProcessId(ProcessHandle.current().pid()).build();

  private final Vertx vertx = Vertx.vertx();
  private final Clock clock = Clock.fixed(TestOpenMeteoServer.NOW, ZoneOffset.UTC);
  private final TestOpenMeteoServer openMeteo = new TestOpenMeteoServer(vertx);
  private final TestPubSubBroker broker = new TestPubSubBroker();
  private HttpClient httpClient;
  private GrpcClient grpcClient;
  private ForecastCache cache;
  private int port;

  @BeforeEach
  void startServer() throws IOException, TimeoutException {
    openMeteo.listen().await(5, TimeUnit.SECONDS);
    try (ServerSocket socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    httpClient = vertx.createHttpClient();
    grpcClient = GrpcClient.client(vertx);
    cache = new ForecastCache(new ForecastClient(httpClient, openMeteo.getUrl(), UnitSystem.METRIC, clock),
        new TestStateStore(clock), broker);
    vertx.deployVerticle(new WeatherServer(port, "7", cache, broker)).await(5, TimeUnit.SECONDS);
  }

  @AfterEach
  void closeVertx() throws TimeoutException {
    vertx.close().await(5, TimeUnit.SECONDS);
  }

  @Test
  void getsTheForecastFromOpenMeteo() throws TimeoutException {
    Answer answer = getForecast(PRAGUE);

    assertThat(answer).isEqualTo(new Answer(GrpcStatus.OK, null, List.of(SENT)));
    assertThat(openMeteo.getUris()).containsExactly("/v1/forecast?latitude=50.08&longitude=14.42"
        + "&current=temperature_2m,wind_speed_10m&temperature_unit=celsius&wind_speed_unit=kmh");
  }

  @Test
  void getsTheForecastFromTheCacheTheSecondTime() throws TimeoutException {
    getForecast(PRAGUE);

    Answer answer = getForecast(PRAGUE);

    assertThat(answer).isEqualTo(new Answer(GrpcStatus.OK, null, List.of(SENT.toBuilder().setCached(true)
        .build())));
    assertThat(openMeteo.getUris()).hasSize(1);
    assertThat(broker.getEvents("forecasts")).hasSize(1);
  }

  @Test
  void asksForTheLatitude() throws TimeoutException {
    Answer answer = getForecast(GetForecastRequest.newBuilder().setLongitude(14.42).build());

    assertThat(answer).isEqualTo(new Answer(GrpcStatus.INVALID_ARGUMENT, "Field 'latitude' is missing.", List.of()));
    assertThat(getForecast(GetForecastRequest.getDefaultInstance()).message()).isEqualTo(
        "Field 'latitude' is missing.");
  }

  @Test
  void asksForTheLongitude() throws TimeoutException {
    Answer answer = getForecast(GetForecastRequest.newBuilder().setLatitude(50.08).build());

    assertThat(answer).isEqualTo(new Answer(GrpcStatus.INVALID_ARGUMENT, "Field 'longitude' is missing.",
        List.of()));
    assertThat(openMeteo.getUris()).isEmpty();
  }

  @ParameterizedTest(name = "{0}, {1}")
  @CsvSource(delimiter = '|', textBlock = """
      NaN       | 14.42     | Latitude 'NaN' is not a number of degrees, such as 50.08.
      50.08     | Infinity  | Longitude 'Infinity' is not a number of degrees, such as 14.42.
      95        | 14.42     | Latitude '95.0' is not from -90 to 90.
      50.08     | -181      | Longitude '-181.0' is not from -180 to 180.
      """)
  void refusesAPlaceThatIsNotOnEarth(double latitude, double longitude, String message) throws TimeoutException {
    Answer answer = getForecast(GetForecastRequest.newBuilder().setLatitude(latitude).setLongitude(longitude)
        .build());

    assertThat(answer).isEqualTo(new Answer(GrpcStatus.INVALID_ARGUMENT, message, List.of()));
    assertThat(openMeteo.getUris()).isEmpty();
  }

  @Test
  void failsWhenOpenMeteoFails() throws TimeoutException {
    openMeteo.setStatus(500);

    Answer answer = getForecast(PRAGUE);

    assertThat(answer).isEqualTo(new Answer(GrpcStatus.UNAVAILABLE, "Open-Meteo returned status 500: down",
        List.of()));
  }

  @Test
  void subscribesToTheTopicOfTheForecasts() {
    assertThat(broker.getSubscriptions()).singleElement().satisfies(subscription -> {
      assertThat(subscription.getOptions().getName()).isEqualTo("weather");
      assertThat(subscription.getOptions().getTopic()).isEqualTo("forecasts");
    });
  }

  @Test
  void streamsAFetchedForecastToEveryOpenStream() throws TimeoutException, InterruptedException {
    Stream first = openStream();
    Stream second = openStream();

    getForecast(PRAGUE);

    assertThat(first.forecasts().poll(5, TimeUnit.SECONDS)).isEqualTo(SENT);
    assertThat(second.forecasts().poll(5, TimeUnit.SECONDS)).isEqualTo(SENT);
  }

  @Test
  void streamsAForecastThatAnotherServicePublished() throws TimeoutException, InterruptedException {
    Stream stream = openStream();

    broker.publish("forecasts", new PubSubEvent().setType("dev.cloudeko.example.weather.forecast.fetched")
        .setData(Buffer.buffer(TestOpenMeteoServer.CURRENT.toByteArray()))).await(5, TimeUnit.SECONDS);

    assertThat(stream.forecasts().poll(5, TimeUnit.SECONDS)).isEqualTo(SENT);
  }

  @Test
  void streamsNothingForAForecastFromTheCache() throws TimeoutException, InterruptedException {
    Stream stream = openStream();

    getForecast(PRAGUE);
    getForecast(PRAGUE);
    getForecast(REYKJAVIK);

    assertThat(stream.forecasts().poll(5, TimeUnit.SECONDS).getLatitude()).isEqualTo(50.08);
    assertThat(stream.forecasts().poll(5, TimeUnit.SECONDS).getLatitude()).isEqualTo(64.15);
  }

  @Test
  void acknowledgesEachEvent() throws TimeoutException, InterruptedException {
    Stream stream = openStream();

    getForecast(PRAGUE);
    getForecast(REYKJAVIK);
    stream.forecasts().poll(5, TimeUnit.SECONDS);
    stream.forecasts().poll(5, TimeUnit.SECONDS);

    assertThat(broker.getDeliveries()).hasSize(2).allSatisfy(delivery -> delivery.getAcknowledgment().await(5,
        TimeUnit.SECONDS));
  }

  @Test
  void acknowledgesAnEventThatIsNotAForecastWithoutSendingIt() throws TimeoutException, InterruptedException {
    Stream stream = openStream();

    broker.publish("forecasts", new PubSubEvent().setType("dev.cloudeko.example.weather.forecast.fetched")
        .setData(Buffer.buffer("not a forecast"))).await(5, TimeUnit.SECONDS);
    getForecast(PRAGUE);

    assertThat(stream.forecasts().poll(5, TimeUnit.SECONDS)).isEqualTo(SENT);
    assertThat(broker.getDeliveries()).hasSize(2).allSatisfy(delivery -> delivery.getAcknowledgment().await(5,
        TimeUnit.SECONDS));
  }

  @Test
  void acknowledgesAnEventWhenNoStreamIsOpen() throws TimeoutException {
    getForecast(PRAGUE);

    assertThat(broker.getDeliveries()).singleElement().satisfies(delivery -> delivery.getAcknowledgment().await(5,
        TimeUnit.SECONDS));
  }

  @Test
  void keepsStreamingToTheOtherStreamsWhenOneIsCancelled() throws TimeoutException, InterruptedException {
    Stream cancelled = openStream();
    Stream open = openStream();

    cancelled.call().cancel();
    getForecast(PRAGUE);
    getForecast(REYKJAVIK);

    assertThat(open.forecasts().poll(5, TimeUnit.SECONDS).getLatitude()).isEqualTo(50.08);
    assertThat(open.forecasts().poll(5, TimeUnit.SECONDS).getLatitude()).isEqualTo(64.15);
    assertThat(cancelled.forecasts()).isEmpty();
  }

  @Test
  void failsToStartWhenPubSubDoesNotRun() {
    TestPubSubBroker stopped = new TestPubSubBroker();
    stopped.stop();

    assertThatThrownBy(() -> vertx.deployVerticle(new WeatherServer(0, "7", cache, stopped)).await(5,
        TimeUnit.SECONDS)).hasMessage("The pub/sub service does not run.");
  }

  @Test
  void isNotReadyOnRequest() throws TimeoutException {
    send(HttpMethod.POST, "/ready?value=false");

    assertThat(send(HttpMethod.GET, "/ready").status()).isEqualTo(503);
    assertThat(send(HttpMethod.GET, "/healthz").status()).isEqualTo(200);
    assertThat(getForecast(PRAGUE).status()).isEqualTo(GrpcStatus.OK);
  }

  @Test
  void isReadyAgainOnRequest() throws TimeoutException {
    send(HttpMethod.POST, "/ready?value=false");
    send(HttpMethod.POST, "/ready?value=true");

    assertThat(send(HttpMethod.GET, "/ready")).isEqualTo(new Response(200, "ready\n"));
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"/", "/weather?latitude=50.08&longitude=14.42", "/crash"})
  void respondsToAnotherPathWithNotFound(String uri) throws TimeoutException {
    assertThat(send(HttpMethod.GET, uri).status()).isEqualTo(404);
  }

  private Answer getForecast(GetForecastRequest request) throws TimeoutException {
    return grpcClient.request(SocketAddress.inetSocketAddress(port, "127.0.0.1"), WeatherServiceGrpcClient.GetForecast)
        .compose(call -> call.send(request))
        .compose(response -> response.collect(Collectors.toList()).map(forecasts -> new Answer(response.status(),
            response.statusMessage(), forecasts)))
        .await(5, TimeUnit.SECONDS);
  }

  private Stream openStream() throws TimeoutException {
    GrpcClientRequest<StreamForecastsRequest, Forecast> call = grpcClient.request(SocketAddress.inetSocketAddress(
        port, "127.0.0.1"), WeatherServiceGrpcClient.StreamForecasts).await(5, TimeUnit.SECONDS);
    BlockingQueue<Forecast> forecasts = new LinkedBlockingQueue<>();
    call.send(StreamForecastsRequest.getDefaultInstance()).await(5, TimeUnit.SECONDS).handler(forecasts::add);
    return new Stream(call, forecasts);
  }

  private Response send(HttpMethod method, String uri) throws TimeoutException {
    return httpClient.request(method, port, "127.0.0.1", uri).compose(HttpClientRequest::send)
        .compose(response -> response.body().map(body -> new Response(response.statusCode(), body.toString())))
        .await(5, TimeUnit.SECONDS);
  }

  private record Answer(GrpcStatus status, String message, List<Forecast> forecasts) {
  }

  private record Stream(GrpcClientRequest<StreamForecastsRequest, Forecast> call, BlockingQueue<Forecast> forecasts) {
  }

  private record Response(int status, String body) {
  }
}
