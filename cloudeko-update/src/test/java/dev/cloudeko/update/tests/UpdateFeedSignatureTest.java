package dev.cloudeko.update.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.update.UpdateFeed;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UpdateFeedSignatureTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final String FEED = """
      {"packages": {"weather": [{"version": "1.2.0", "targets": {"linux-x64": {"sha256": "%s"}}}]}}
      """.formatted("9f2c".repeat(16));

  private Vertx vertx;
  private FeedServer server;

  @BeforeEach
  void startServer(Vertx vertx) throws TimeoutException, GeneralSecurityException {
    this.vertx = vertx;
    server = new FeedServer(new FeedKey());
    vertx.deployVerticle(server).await(TIMEOUT);
  }

  @Test
  void readsAFeedWhoseSignatureMatchesTheKey() throws GeneralSecurityException, TimeoutException {
    server.publish(FEED);

    assertThat(UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(TIMEOUT)).hasSize(1);
  }

  @Test
  void failsWhenTheFeedChangedAfterItWasSigned() throws GeneralSecurityException {
    server.publish(FEED);
    server.putFile(FeedServer.FEED_PATH, Buffer.buffer(FEED.replace("1.2.0", "6.6.6")));

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + server.getFeedUrl() + " does not match the key of updates.");
  }

  @Test
  void failsWhenTheSignatureIsOfTheSameJsonWrittenOtherwise() throws GeneralSecurityException {
    server.publish(FEED);
    server.putFile(FeedServer.FEED_PATH, Buffer.buffer(FEED.replace(": ", ":")));

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageEndingWith(
        " does not match the key of updates.");
  }

  @Test
  void failsWhenAnotherKeySignedTheFeed() throws GeneralSecurityException {
    server.publish(FEED);

    String otherKey = new FeedKey().getKey();

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdatesWithKey(otherKey,
        "weather")).read().await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + server.getFeedUrl() + " does not match the key of updates.");
  }

  @Test
  void failsOnASignatureThatIsNotBase64() throws GeneralSecurityException {
    server.publish(FEED);
    server.putFile(FeedServer.SIGNATURE_PATH, Buffer.buffer("not base64!"));

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageStartingWith(
        "The signature of the update feed " + server.getFeedUrl() + " cannot be checked against the key of updates: ");
  }

  @Test
  void failsOnAMalformedKey() throws GeneralSecurityException {
    server.publish(FEED);

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdatesWithKey("ed25519:AAAA",
        "weather")).read().await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + server.getFeedUrl() + " cannot be checked against the key of updates: the key has 3 bytes, and an ed25519"
        + " key has 32");
  }

  @Test
  void failsWithoutASignature() throws GeneralSecurityException {
    server.publish(FEED);
    server.removeFile(FeedServer.SIGNATURE_PATH);

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage(server.getFeedUrl()
        + ".sig returned HTTP status 404.");
  }

  @Test
  void failsWithoutAFeedAndAsksNoSignature() {
    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage(server.getFeedUrl()
        + " returned HTTP status 404.");
    assertThat(server.getRequestedPaths()).containsExactly(FeedServer.FEED_PATH);
  }

  @Test
  void checksTheSignatureBeforeTheFormOfTheFeed() throws GeneralSecurityException {
    server.publish("not json");
    server.putFile(FeedServer.FEED_PATH, Buffer.buffer("not json either"));

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class);
  }
}
