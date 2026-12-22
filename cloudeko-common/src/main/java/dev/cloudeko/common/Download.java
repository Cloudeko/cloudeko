package dev.cloudeko.common;

import dev.cloudeko.common.impl.DownloadImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;

/**
 * A download of an HTTP or HTTPS URL that follows redirects. A status other than 2xx fails the download with an
 * {@link java.io.IOException} that names the URL and the status.
 */
public interface Download {

  static Download create(Vertx vertx) {
    return new DownloadImpl(vertx);
  }

  Future<Buffer> get(String url);

}
