package dev.cloudeko.update.tests;

import dev.cloudeko.model.PackageDefinition;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.UpdateDefinition;
import io.vertx.core.Future;
import io.vertx.core.VerticleBase;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerRequest;
import java.security.GeneralSecurityException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

final class FeedServer extends VerticleBase {

  static final String FEED_PATH = "/weather/feed.json";
  static final String SIGNATURE_PATH = "/weather/feed.json.sig";

  private final FeedKey key;
  private final Map<String, Buffer> files = new ConcurrentHashMap<>();
  private final List<String> requestedPaths = new CopyOnWriteArrayList<>();
  private HttpServer server;

  FeedServer(FeedKey key) {
    this.key = key;
  }

  @Override
  public Future<?> start() {
    server = vertx.createHttpServer().requestHandler(this::respond);
    return server.listen(0);
  }

  void publish(String feed) throws GeneralSecurityException {
    Buffer content = Buffer.buffer(feed);
    putFile(FEED_PATH, content);
    putFile(SIGNATURE_PATH, key.sign(content));
  }

  void putFile(String path, Buffer content) {
    files.put(path, content);
  }

  void removeFile(String path) {
    files.remove(path);
  }

  String getFeedUrl() {
    return "http://localhost:" + server.actualPort() + FEED_PATH;
  }

  UpdateDefinition createUpdates(String... packages) {
    return createUpdatesWithKey(key.getKey(), packages);
  }

  UpdateDefinition createUpdatesWithKey(String publicKey, String... packages) {
    Map<String, PackageDefinition> definitions = new LinkedHashMap<>();
    for (String name : packages) {
      definitions.put(name, new PackageDefinition(name, new ResourceAddress("artifacts", name), name + "-version",
          null));
    }
    return new UpdateDefinition(getFeedUrl(), publicKey, definitions, null);
  }

  List<String> getRequestedPaths() {
    return requestedPaths;
  }

  private void respond(HttpServerRequest request) {
    requestedPaths.add(request.path());
    Buffer content = files.get(request.path());
    if (content == null) {
      request.response().setStatusCode(404).end();
    } else {
      request.response().end(content);
    }
  }
}
