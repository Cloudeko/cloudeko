package dev.cloudeko.common.impl;

import dev.cloudeko.common.Download;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.VertxException;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import java.io.IOException;

public final class DownloadImpl implements Download {

  private final HttpClient client;

  public DownloadImpl(Vertx vertx) {
    this.client = vertx.createHttpClient();
  }

  @Override
  public Future<Buffer> get(String url) {
    RequestOptions options;
    try {
      options = new RequestOptions().setAbsoluteURI(url).setFollowRedirects(true);
    } catch (VertxException e) {
      return Future.failedFuture(new IOException(url + " is not a URL.", e));
    }
    return client.request(options)
        .compose(HttpClientRequest::send)
        .recover(failure -> Future.failedFuture(new IOException(url + " cannot be downloaded: " + failure
            .getMessage(), failure)))
        .compose(response -> body(url, response));
  }

  private Future<Buffer> body(String url, HttpClientResponse response) {
    if (response.statusCode() / 100 != 2) {
      return Future.failedFuture(new IOException(url + " returned HTTP status " + response.statusCode() + "."));
    }
    return response.body();
  }
}
