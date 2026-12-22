package dev.cloudeko.update.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.update.UpdateFeed;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(VertxExtension.class)
class MalformedUpdateFeedTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private Vertx vertx;
  private FeedServer server;

  @BeforeEach
  void startServer(Vertx vertx) throws TimeoutException, GeneralSecurityException {
    this.vertx = vertx;
    server = new FeedServer(new FeedKey());
    vertx.deployVerticle(server).await(TIMEOUT);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      not JSON                    | {"packages":
      a list                      | [{"packages": {}}]
      packages that are a list    | {"packages": []}
      packages that are text      | {"packages": "weather"}
      versions that are an object | {"packages": {"weather": {"version": "1.2.0", "targets": {}}}}
      versions that are text      | {"packages": {"weather": "1.2.0"}}
      a version that is text      | {"packages": {"weather": ["1.2.0"]}}
      a version that is null      | {"packages": {"weather": [null]}}
      targets that are a list     | {"packages": {"weather": [{"version": "1.2.0", "targets": []}]}}
      targets that are text       | {"packages": {"weather": [{"version": "1.2.0", "targets": "linux-x64"}]}}
      notes that are a number     | {"packages": {"weather": [{"version": "1.2.0", "targets": {}, "notes": 5}]}}
      notes that are an object    | {"packages": {"weather": [{"version": "1.2.0", "targets": {}, "notes": {}}]}}
      """)
  void failsOnAFeedOfAnotherForm(String problem, String feed) throws GeneralSecurityException {
    server.publish(feed);

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessageStartingWith("The update feed " + server
        .getFeedUrl() + " is not a feed: ");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      an empty object             | {}
      packages that are null      | {"packages": null}
      only other fields           | {"package": {"weather": []}}
      """)
  void failsOnAFeedWithoutPackages(String problem, String feed) throws GeneralSecurityException {
    server.publish(feed);

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage("The update feed " + server.getFeedUrl()
        + " is not a feed: it has no packages");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      no targets                  | {"version": "1.2.0"}
      targets that are null       | {"version": "1.2.0", "targets": null}
      """)
  void failsOnAVersionWithoutTargets(String problem, String version) throws GeneralSecurityException {
    server.publish("{\"packages\": {\"weather\": [" + version + "]}}");

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage("The update feed " + server.getFeedUrl()
        + " is not a feed: it has a version without its targets");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      no version                  | {"targets": {}}
      a version that is null      | {"version": null, "targets": {}}
      a version that is a number  | {"version": 1.10, "targets": {}}
      a version that is true      | {"version": true, "targets": {}}
      a version that is a list    | {"version": ["1.2.0"], "targets": {}}
      an empty version            | {"version": "", "targets": {}}
      a version with a space      | {"version": "1.2 beta", "targets": {}}
      a version with a slash      | {"version": "../1.2.0", "targets": {}}
      """)
  void failsOnAVersionWithoutAVersionThatIsAWord(String problem, String version) throws GeneralSecurityException {
    server.publish("{\"packages\": {\"weather\": [" + version + "]}}");

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage("The update feed " + server.getFeedUrl()
        + " is not a feed: it has a version without its version, or one that is not a word");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      a target that is text       | "9f2c"
      a target that is null       | null
      no sha256                   | {}
      a sha256 that is null       | {"sha256": null}
      a sha256 that is a number   | {"sha256": 1234}
      a sha256 that is an object  | {"sha256": {"value": "9f2c"}}
      a sha256 that is a list     | {"sha256": ["9f2c"]}
      """)
  void failsOnATargetWithoutASha256ThatIsText(String problem, String target) throws GeneralSecurityException {
    server.publish("{\"packages\": {\"weather\": [{\"version\": \"1.2.0\", \"targets\": {\"linux-x64\": " + target
        + "}}]}}");

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage("The update feed " + server.getFeedUrl()
        + " is not a feed: it has a target without its sha256, or one that is not 64 lowercase hexadecimal digits");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', textBlock = """
      63 digits               | 9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2
      65 digits               | 9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2ca
      uppercase digits        | 9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C
      a digit that is not hex | 9f2g9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c
      the algorithm in front  | sha256:9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c
      a space in it           | 9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f 2
      no digits               | ''
      """)
  void failsOnASha256ThatIsNot64LowercaseHexadecimalDigits(String problem, String sha256)
      throws GeneralSecurityException {
    server.publish("{\"packages\": {\"weather\": [{\"version\": \"1.2.0\", \"targets\": {\"linux-x64\": "
        + "{\"sha256\": \"" + sha256 + "\"}}}]}}");

    Throwable failure = catchThrowable(() -> UpdateFeed.create(vertx, server.createUpdates("weather")).read().await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage("The update feed " + server.getFeedUrl()
        + " is not a feed: it has a target without its sha256, or one that is not 64 lowercase hexadecimal digits");
  }
}
