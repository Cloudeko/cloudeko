package dev.cloudeko.it.server;

import static org.assertj.core.api.Assertions.assertThat;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.RequestOptions;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.SocketAddress;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

final class JsonClient {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final Vertx vertx;
  private final HttpClient client;
  private final SocketAddress address;

  JsonClient(Vertx vertx, String socket) {
    this.vertx = vertx;
    client = vertx.createHttpClient();
    address = SocketAddress.domainSocketAddress(socket);
  }

  JsonResponse get(String path) throws TimeoutException {
    return send(HttpMethod.GET, path, Buffer.buffer());
  }

  JsonResponse post(String path, JsonObject body) throws TimeoutException {
    return send(HttpMethod.POST, path, body.toBuffer());
  }

  JsonObject awaitOperation(JsonResponse started) throws TimeoutException {
    JsonObject operation = operation(started);
    while (operation.getString("state").equals("OPERATION_STATE_RUNNING")) {
      vertx.timer(100).await(TIMEOUT);
      operation = operation(get("/v1/environments/dev/operations/" + operation.getString("id")));
    }
    return operation;
  }

  private JsonObject operation(JsonResponse response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return response.toJson();
  }

  private JsonResponse send(HttpMethod method, String path, Buffer body) throws TimeoutException {
    RequestOptions options = new RequestOptions().setServer(address)
        .setHost("localhost")
        .setMethod(method)
        .setURI(path)
        .putHeader(HttpHeaders.CONTENT_TYPE, "application/json");
    return client.request(options).compose(request -> request.send(body).compose(this::read)).await(TIMEOUT);
  }

  private Future<JsonResponse> read(HttpClientResponse response) {
    return response.body().map(content -> new JsonResponse(response.statusCode(), content.toString()));
  }

  record JsonResponse(int statusCode, String body) {

    JsonObject toJson() {
      return new JsonObject(body);
    }
  }
}
