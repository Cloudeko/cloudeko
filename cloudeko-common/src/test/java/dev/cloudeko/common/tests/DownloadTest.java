package dev.cloudeko.common.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.Download;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class DownloadTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final Buffer large = Buffer.buffer(new byte[3 * 1024 * 1024]);
  private HttpServer server;
  private Download download;
  private Download slowDownload;

  @BeforeEach
  void startServer(Vertx vertx) throws TimeoutException {
    server = vertx.createHttpServer().requestHandler(this::respond).listen(0).await(TIMEOUT);
    download = Download.create(vertx);
    slowDownload = Download.create(new SlowCaller(vertx, vertx).as(Vertx.class));
  }

  private String url(String path) {
    return "http://localhost:" + server.actualPort() + path;
  }

  private void respond(HttpServerRequest request) {
    String path = request.path();
    if (path.equals("/weather.jar")) {
      request.response().end("the weather jar");
    } else if (path.equals("/large.bin")) {
      request.response().end(large);
    } else if (path.equals("/empty")) {
      request.response().setStatusCode(204).end();
    } else if (path.equals("/created")) {
      request.response().setStatusCode(201).end("created");
    } else if (path.startsWith("/moved/")) {
      request.response().setStatusCode(Integer.parseInt(path.substring(7))).putHeader("Location", url(
          "/weather.jar")).end();
    } else if (path.equals("/relative")) {
      request.response().setStatusCode(302).putHeader("Location", "weather.jar").end();
    } else if (path.equals("/twice")) {
      request.response().setStatusCode(302).putHeader("Location", "/moved/301").end();
    } else if (path.equals("/to-missing")) {
      request.response().setStatusCode(302).putHeader("Location", "/missing").end();
    } else if (path.equals("/loop")) {
      request.response().setStatusCode(302).putHeader("Location", "/loop").end();
    } else if (path.equals("/broken")) {
      request.response().setStatusCode(500).end("broken");
    } else if (path.equals("/unavailable")) {
      request.response().setStatusCode(503).end();
    } else {
      request.response().setStatusCode(404).end("not found");
    }
  }

  @Test
  void givesTheBodyOfTheUrl() throws TimeoutException {
    assertThat(download.get(url("/weather.jar")).await(TIMEOUT).toString()).isEqualTo("the weather jar");
  }

  @Test
  void givesALargeBodyWhole() throws TimeoutException {
    assertThat(download.get(url("/large.bin")).await(TIMEOUT)).isEqualTo(large);
  }

  @Test
  void givesAnEmptyBody() throws TimeoutException {
    assertThat(download.get(url("/empty")).await(TIMEOUT).length()).isZero();
  }

  @Test
  void givesTheBodyOfAnySuccessStatus() throws TimeoutException {
    assertThat(download.get(url("/created")).await(TIMEOUT).toString()).isEqualTo("created");
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(ints = { 301, 302, 303, 307, 308 })
  void followsARedirect(int status) throws TimeoutException {
    assertThat(download.get(url("/moved/" + status)).await(TIMEOUT).toString()).isEqualTo("the weather jar");
  }

  @Test
  void followsARedirectToARelativeUrl() throws TimeoutException {
    assertThat(download.get(url("/relative")).await(TIMEOUT).toString()).isEqualTo("the weather jar");
  }

  @Test
  void followsOneRedirectAfterAnother() throws TimeoutException {
    assertThat(download.get(url("/twice")).await(TIMEOUT).toString()).isEqualTo("the weather jar");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(delimiter = '|', textBlock = """
      /weather.jar | the weather jar
      /created     | created
      /moved/302   | the weather jar
      /twice       | the weather jar
      """)
  void givesTheBodyToACallerThatIsSlowerThanTheServer(String path, String body) throws TimeoutException {
    assertThat(slowDownload.get(url(path)).await(TIMEOUT).toString()).isEqualTo(body);
  }

  @Test
  void givesALargeBodyWholeToACallerThatIsSlowerThanTheServer() throws TimeoutException {
    assertThat(slowDownload.get(url("/large.bin")).await(TIMEOUT).length()).isEqualTo(large.length());
  }

  @Test
  void failsOnAMissingFileWithTheUrlAndTheStatus() {
    Throwable failure = catchThrowable(() -> download.get(url("/missing")).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage(url("/missing")
        + " returned HTTP status 404.");
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = { "/broken", "/unavailable" })
  void failsOnAServerError(String path) {
    Throwable failure = catchThrowable(() -> download.get(url(path)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessageStartingWith(url(path)
        + " returned HTTP status 5");
  }

  @Test
  void failsOnARedirectToAMissingFileWithTheUrlItWasGiven() {
    Throwable failure = catchThrowable(() -> download.get(url("/to-missing")).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage(url("/to-missing")
        + " returned HTTP status 404.");
  }

  @Test
  void failsOnARedirectWithoutEnd() {
    Throwable failure = catchThrowable(() -> download.get(url("/loop")).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessage(url("/loop")
        + " returned HTTP status 302.");
  }

  @Test
  void failsWhenNothingListens() throws TimeoutException {
    String closed = url("/weather.jar");
    server.close().await(TIMEOUT);

    Throwable failure = catchThrowable(() -> download.get(closed).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IOException.class).hasMessageStartingWith(closed + " cannot be downloaded: ");
  }

  @Test
  void failsOnTextThatIsNotAUrl() {
    Future<Buffer> body = download.get("not a url");

    assertThat(catchThrowable(() -> body.await(TIMEOUT))).isInstanceOf(IOException.class).hasMessage(
        "not a url is not a URL.");
  }
}
