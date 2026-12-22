package dev.cloudeko.orchestrator.tests;

import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.TimeoutException;

final class UpdateFeedServer {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final Vertx vertx;
  private final KeyPair keys;
  private Buffer feed = Buffer.buffer();
  private Buffer signature = Buffer.buffer();
  private HttpServer server;

  UpdateFeedServer(Vertx vertx) throws GeneralSecurityException {
    this.vertx = vertx;
    this.keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
  }

  UpdateFeedServer listen() throws TimeoutException {
    server = vertx.createHttpServer().requestHandler(request -> {
      switch (request.path()) {
        case "/feed.json" -> request.response().end(feed);
        case "/feed.json.sig" -> request.response().end(signature);
        default -> request.response().setStatusCode(404).end();
      }
    }).listen(0, "127.0.0.1").await(TIMEOUT);
    return this;
  }

  String getFeed() {
    return "http://127.0.0.1:" + server.actualPort() + "/feed.json";
  }

  String getKey() {
    byte[] encoded = keys.getPublic().getEncoded();
    return "ed25519:" + Base64.getEncoder().encodeToString(Arrays.copyOfRange(encoded, encoded.length - 32,
        encoded.length));
  }

  UpdateFeedServer publish(JsonObject content) throws GeneralSecurityException {
    feed = Buffer.buffer(content.encode());
    Signature signer = Signature.getInstance("Ed25519");
    signer.initSign(keys.getPrivate());
    signer.update(feed.getBytes());
    signature = Buffer.buffer(Base64.getEncoder().encodeToString(signer.sign()));
    return this;
  }

  UpdateFeedServer replaceWithoutSigning(JsonObject content) {
    feed = Buffer.buffer(content.encode());
    return this;
  }
}
