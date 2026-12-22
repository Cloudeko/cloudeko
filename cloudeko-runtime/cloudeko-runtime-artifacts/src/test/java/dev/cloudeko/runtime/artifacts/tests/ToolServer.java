package dev.cloudeko.runtime.artifacts.tests;

import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class ToolServer {

  private final Vertx vertx;
  private final AtomicInteger requests = new AtomicInteger();
  private final Map<String, Buffer> filesByPath = new ConcurrentHashMap<>();
  private int port;

  ToolServer(Vertx vertx) {
    this.vertx = vertx;
  }

  ToolServer listen() throws TimeoutException {
    port = vertx.createHttpServer().requestHandler(request -> {
      requests.incrementAndGet();
      Buffer file = filesByPath.get(request.path());
      if (file == null) {
        request.response().setStatusCode(404).end();
      } else {
        request.response().end(file);
      }
    }).listen(0, "127.0.0.1").await(Duration.ofSeconds(10)).actualPort();
    return this;
  }

  String serve(String path, Buffer content) {
    filesByPath.put(path, content);
    return "http://127.0.0.1:" + port + path;
  }

  int countRequests() {
    return requests.get();
  }

  Buffer zip(String script) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("tool-1.0/bin/tool"));
      zip.write(script.getBytes());
      zip.closeEntry();
    }
    return Buffer.buffer(bytes.toByteArray());
  }

  String sha256(Buffer content) throws NoSuchAlgorithmException {
    return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes()));
  }
}
