package dev.cloudeko.cli.tests;

import dev.cloudeko.common.testing.ProjectFolder;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.TimeoutException;

public final class TestFeedServer {

  public static final String TARGET = (System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows")
      ? "windows"
      : System.getProperty("os.name").toLowerCase(Locale.ROOT)) + "-"
      + switch (System.getProperty(
          "os.arch")) {
        case "amd64", "x86_64" -> "x64";
        case "aarch64" -> "arm64";
        default -> System.getProperty("os.arch");
      };

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final Vertx vertx;
  private final KeyPair keys;
  private final JsonArray versions = new JsonArray();
  private int port;

  public TestFeedServer(Vertx vertx) throws GeneralSecurityException {
    this.vertx = vertx;
    this.keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
  }

  public TestFeedServer start() throws TimeoutException {
    port = vertx.createHttpServer().requestHandler(this::serve).listen(0, "127.0.0.1").await(TIMEOUT).actualPort();
    return this;
  }

  public TestFeedServer addVersion(String version, String notes, String target) throws GeneralSecurityException {
    String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(createFile(version)
        .getBytes(StandardCharsets.UTF_8)));
    versions.add(new JsonObject().put("version", version).put("notes", notes).put("targets", new JsonObject().put(
        target, new JsonObject().put("sha256", digest))));
    return this;
  }

  public String getKey() {
    byte[] encoded = keys.getPublic().getEncoded();
    return "ed25519:" + Base64.getEncoder().encodeToString(Arrays.copyOfRange(encoded, encoded.length - 32,
        encoded.length));
  }

  public String getFeedUrl() {
    return "http://127.0.0.1:" + port + "/feed.json";
  }

  public void writeProject(ProjectFolder project) {
    project.config("""
        name: app
        version: 1.0.0
        labels:
          os: [linux, mac os x, windows]
          arch: [x64, arm64]
        targets:
          - {os: linux, arch: x64}
          - {os: linux, arch: arm64}
          - {os: mac os x, arch: x64}
          - {os: mac os x, arch: arm64}
          - {os: windows, arch: x64}
          - {os: windows, arch: arm64}
        environments:
          dev: {mode: live, values: dev.vars.yaml}
        variables:
          app-version: {type: string}
        artifacts:
          app: {url: "http://127.0.0.1:%d/app/${var.app-version}/app.txt"}
        workloads:
          show:
            run: once
            command: [/bin/sh, -c, "cat ${artifacts.app.dir}/app.txt"]
        updates:
          feed: %s
          key: %s
          packages:
            app: {artifact: artifacts.app, version: var.app-version}
        """.formatted(port, getFeedUrl(), getKey())).file("dev.vars.yaml", "app-version: \"1\"\n");
  }

  private String createFile(String version) {
    return "app " + version + "\n";
  }

  private void serve(HttpServerRequest request) {
    Buffer feed = Buffer.buffer(new JsonObject().put("packages", new JsonObject().put("app", versions)).encode());
    String path = request.path();
    if (path.equals("/feed.json")) {
      request.response().end(feed);
    } else if (path.equals("/feed.json.sig")) {
      request.response().end(sign(feed));
    } else if (path.startsWith("/app/") && path.endsWith("/app.txt")) {
      request.response().end(createFile(path.substring("/app/".length(), path.length() - "/app.txt".length())));
    } else {
      request.response().setStatusCode(404).end();
    }
  }

  private String sign(Buffer feed) {
    try {
      Signature signature = Signature.getInstance("Ed25519");
      signature.initSign(keys.getPrivate());
      signature.update(feed.getBytes());
      return Base64.getEncoder().encodeToString(signature.sign());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }
}
