package dev.cloudeko.dist.tests;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

final class UpdateFeedServer {

  private final Map<String, byte[]> files = new HashMap<>();
  private final HttpServer server;
  private final KeyPair keys;

  UpdateFeedServer() throws IOException, GeneralSecurityException {
    keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      byte[] body = files.get(exchange.getRequestURI().getPath());
      exchange.sendResponseHeaders(body == null ? 404 : 200, body == null ? -1 : body.length);
      if (body != null) {
        exchange.getResponseBody().write(body);
      }
      exchange.close();
    });
    server.start();
    byte[] feed = """
        {"packages": {"app": [
          {"version": "2", "notes": "The second version", "targets": {"linux-x64": {"sha256": "%1$s"}}},
          {"version": "1", "notes": "The first version", "targets": {"linux-x64": {"sha256": "%1$s"}}}
        ]}}
        """.formatted("0".repeat(64)).getBytes(StandardCharsets.UTF_8);
    Signature signature = Signature.getInstance("Ed25519");
    signature.initSign(keys.getPrivate());
    signature.update(feed);
    files.put("/feed.json", feed);
    files.put("/feed.json.sig", Base64.getEncoder().encode(signature.sign()));
  }

  Path writeProject(Path project) throws IOException {
    byte[] encoded = keys.getPublic().getEncoded();
    String key = Base64.getEncoder().encodeToString(Arrays.copyOfRange(encoded, encoded.length - 32,
        encoded.length));
    String address = "http://127.0.0.1:" + server.getAddress().getPort();
    Files.writeString(project.resolve("cloudeko.yaml"), """
        name: app
        version: 1.0.0
        labels:
          os: [linux]
          arch: [x64]
        targets:
          - {os: linux, arch: x64}
        environments:
          dev: {mode: live, values: dev.vars.yaml}
        variables:
          app-version: {type: string, default: "1"}
        artifacts:
          app: {url: "%1$s/app/${var.app-version}/app.txt"}
        updates:
          feed: %1$s/feed.json
          key: ed25519:%2$s
          packages:
            app: {artifact: artifacts.app, version: var.app-version}
        """.formatted(address, key));
    Files.writeString(project.resolve("dev.vars.yaml"), "{}\n");
    Files.writeString(project.resolve("cloudeko.lock"), "{\"" + address + "/app/1/app.txt\": \"sha256:" + "0"
        .repeat(64) + "\"}\n");
    return project;
  }

  void tamper() {
    files.put("/feed.json", new String(files.get("/feed.json"), StandardCharsets.UTF_8).replace("second", "third")
        .getBytes(StandardCharsets.UTF_8));
  }

  void stop() {
    server.stop(0);
  }
}
