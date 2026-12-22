package dev.cloudeko.it.server;

import dev.cloudeko.common.testing.ProjectFolder;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class UpdateProject {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            byte[] body = "version %s".getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
          server.start();
        }
      }
      """;

  private static final String CONFIG = """
      name: app
      version: 1.0.0
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
        port: {type: string}
        app-version: {type: string, default: "1"}
      artifacts:
        package:
          url: http://127.0.0.1:%1$s/app/${var.app-version}/app.zip
          strip: 1
      workloads:
        app:
          run: always
          command: ["${var.java}", "${artifacts.package.dir}/Server.java"]
          env: {PORT: "${var.port}"}
          ready: {http: "http://127.0.0.1:${var.port}/"}
      updates:
        feed: http://127.0.0.1:%1$s/feed.json
        key: %2$s
        packages:
          app: {artifact: artifacts.package, version: var.app-version}
      """;

  private final Map<String, Buffer> files = new ConcurrentHashMap<>();
  private final KeyPair key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
  private final String url;

  UpdateProject(Vertx vertx, ProjectFolder folder) throws GeneralSecurityException, IOException, TimeoutException {
    int served = vertx.createHttpServer().requestHandler(request -> {
      Buffer file = files.get(request.path());
      if (file == null) {
        request.response().setStatusCode(404).end();
      } else {
        request.response().end(file);
      }
    }).listen(0, "127.0.0.1").await(TIMEOUT).actualPort();
    files.put("/app/1/app.zip", zip("1"));
    files.put("/app/2/app.zip", zip("2"));
    byte[] encoded = key.getPublic().getEncoded();
    String publicKey = Base64.getEncoder().encodeToString(Arrays.copyOfRange(encoded, encoded.length - 32,
        encoded.length));
    try (ServerSocket socket = new ServerSocket(0)) {
      url = "http://127.0.0.1:" + socket.getLocalPort();
      folder.config(CONFIG.formatted(served, "ed25519:" + publicKey)).file("dev.vars.yaml", "java: " + JAVA
          + "\nport: " + socket.getLocalPort() + "\n");
    }
  }

  private Buffer zip(String version) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("app-" + version + "/Server.java"));
      zip.write(SERVER.formatted(version).getBytes());
      zip.closeEntry();
    }
    return Buffer.buffer(bytes.toByteArray());
  }

  String findDigest(String version) throws GeneralSecurityException {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(files.get("/app/" + version
        + "/app.zip").getBytes()));
  }

  void publishFeed(String target, PrivateKey signer) throws GeneralSecurityException {
    JsonArray versions = new JsonArray()
        .add(new JsonObject().put("version", "2").put("notes", "The second version").put("targets", new JsonObject()
            .put(target, new JsonObject().put("sha256", findDigest("2")))))
        .add(new JsonObject().put("version", "1").put("targets", new JsonObject().put(target, new JsonObject().put(
            "sha256", findDigest("1")))));
    Buffer feed = new JsonObject().put("packages", new JsonObject().put("app", versions)).toBuffer();
    Signature signature = Signature.getInstance("Ed25519");
    signature.initSign(signer);
    signature.update(feed.getBytes());
    files.put("/feed.json", feed);
    files.put("/feed.json.sig", Buffer.buffer(Base64.getEncoder().encodeToString(signature.sign())));
  }

  PrivateKey getKey() {
    return key.getPrivate();
  }

  String getUrl() {
    return url;
  }
}
