package dev.cloudeko.update.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.update.impl.FeedVerifier;
import io.vertx.core.buffer.Buffer;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FeedVerifierTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final String URL = "https://releases.example.com/weather/feed.json";

  private final Buffer feed = Buffer.buffer("{\"packages\": {}}");
  private FeedKey key;

  @BeforeEach
  void createKey() throws GeneralSecurityException {
    key = new FeedKey();
  }

  @Test
  void givesTheFeedWhenItsSignatureMatchesTheKey() throws GeneralSecurityException, TimeoutException {
    FeedVerifier verifier = new FeedVerifier(key.getKey());

    Buffer verified = verifier.verify(URL, feed, key.sign(feed)).await(TIMEOUT);

    assertThat(verified).isEqualTo(feed);
  }

  @Test
  void acceptsASignatureWithANewLineAfterIt() throws GeneralSecurityException, TimeoutException {
    FeedVerifier verifier = new FeedVerifier(key.getKey());

    Buffer verified = verifier.verify(URL, feed, key.sign(feed).appendString("\n")).await(TIMEOUT);

    assertThat(verified).isEqualTo(feed);
  }

  @Test
  void failsWhenTheFeedChangedAfterItWasSigned() throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier(key.getKey());
    Buffer signature = key.sign(feed);

    Throwable failure = catchThrowable(() -> verifier.verify(URL, Buffer.buffer("{\"packages\":{}}"), signature)
        .await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + URL + " does not match the key of updates.");
  }

  @Test
  void failsWhenAnotherKeySignedTheFeed() throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier(key.getKey());
    Buffer signature = new FeedKey().sign(feed);

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, signature).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + URL + " does not match the key of updates.");
  }

  @Test
  void failsOnAnEmptySignature() {
    FeedVerifier verifier = new FeedVerifier(key.getKey());

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, Buffer.buffer()).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageStartingWith(
        "The signature of the update feed " + URL);
  }

  @Test
  void failsOnASignatureThatIsNotBase64() {
    FeedVerifier verifier = new FeedVerifier(key.getKey());

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, Buffer.buffer("not base64!")).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageStartingWith(
        "The signature of the update feed " + URL + " cannot be checked against the key of updates: ");
  }

  @Test
  void failsOnASignatureOfTheWrongLength() throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier(key.getKey());
    byte[] signature = Base64.getDecoder().decode(key.sign(feed).toString());
    Buffer shortened = Buffer.buffer(Base64.getEncoder().encodeToString(Arrays.copyOf(signature, 63)));

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, shortened).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageStartingWith(
        "The signature of the update feed " + URL);
  }

  @Test
  void failsOnAKeyWithoutItsPrefix() throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier(Base64.getEncoder().encodeToString(key.getRawPublicKey()));

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, key.sign(feed)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + URL + " cannot be checked against the key of updates: the key does not start with ed25519:");
  }

  @Test
  void failsOnAKeyOfAnotherAlgorithm() throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier("rsa:" + Base64.getEncoder().encodeToString(key.getRawPublicKey()));

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, key.sign(feed)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageEndingWith(
        "the key does not start with ed25519:");
  }

  @Test
  void failsOnAKeyThatIsNotBase64() throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier("ed25519:not base64!");

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, key.sign(feed)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessageStartingWith(
        "The signature of the update feed " + URL + " cannot be checked against the key of updates: ");
  }

  @ParameterizedTest(name = "{0} bytes")
  @ValueSource(ints = { 0, 31, 33, 44 })
  void failsOnAKeyThatIsNot32Bytes(int length) throws GeneralSecurityException {
    FeedVerifier verifier = new FeedVerifier("ed25519:" + Base64.getEncoder().encodeToString(Arrays.copyOf(key
        .getRawPublicKey(), length)));

    Throwable failure = catchThrowable(() -> verifier.verify(URL, feed, key.sign(feed)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(GeneralSecurityException.class).hasMessage("The signature of the update feed "
        + URL + " cannot be checked against the key of updates: the key has " + length
        + " bytes, and an ed25519 key has 32");
  }
}
