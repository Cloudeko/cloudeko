package dev.cloudeko.server.tests;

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
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

final class JsonClient {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final HttpClient client;
  private final SocketAddress address;

  JsonClient(Vertx vertx, Path socket) {
    client = vertx.createHttpClient();
    address = SocketAddress.domainSocketAddress(socket.toString());
  }

  JsonResponse get(String path) throws TimeoutException {
    return send(HttpMethod.GET, path, Buffer.buffer());
  }

  JsonResponse post(String path, JsonObject body) throws TimeoutException {
    return send(HttpMethod.POST, path, body.toBuffer());
  }

  private JsonResponse send(HttpMethod method, String path, Buffer body) throws TimeoutException {
    RequestOptions options = new RequestOptions().setServer(address)
        .setHost("localhost")
        .setMethod(method)
        .setURI(path)
        .putHeader(HttpHeaders.CONTENT_TYPE, "application/json");
    Future<HttpClientResponse> response = client.request(options).compose(request -> request.send(body));
    return response.compose(this::read).await(TIMEOUT);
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
