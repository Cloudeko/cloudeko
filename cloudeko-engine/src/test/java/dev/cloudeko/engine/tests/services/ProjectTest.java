package dev.cloudeko.engine.tests.services;

import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.Environment;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.RequestOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;

public abstract class ProjectTest extends ServiceTest {

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;
      import java.nio.file.Files;
      import java.nio.file.Path;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1",
              Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            byte[] body = (System.getenv("GREETING") + " " + System.getenv("TOKEN") + " "
                + Files.readString(Path.of(System.getenv("CONFIG"))) + " "
                + Files.readString(Path.of(System.getenv("VERSION_FILE")))).getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
          server.start();
          System.out.println("listening on " + System.getenv("PORT"));
        }
      }
      """;

  private static final String CONFIG = """
      name: hello
      version: 1.0.0
      labels:
        os: [%1$s]
        arch: [%2$s]
      targets:
        - {os: %1$s, arch: %2$s}
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
        greeting: {type: string, default: hello}
      secrets:
        token: {description: the token of the web server}
      artifacts:
        app: {path: app}
      builds:
        version:
          dir: build
          command: [/bin/sh, -c, "tr -d '\\\\n' < VERSION > out.txt"]
          watch: [VERSION]
          output: out.txt
      files:
        config:
          name: config.txt
          content: "greeting=${var.greeting}"
      workloads:
        migrate:
          run: once
          command: [/bin/sh, -c, "echo migrated > migrated.txt"]
        web:
          run: always
          wait_for: [workloads.migrate]
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env:
            GREETING: ${var.greeting}
            TOKEN: ${secrets.token.value}
            CONFIG: ${files.config.path}
            VERSION_FILE: ${builds.version.output}
            VERSION_DIGEST: ${builds.version.digest}
          ports: [http]
          ready: {http: /ready, port: http}
        client:
          run: once
          command: [/bin/sh, -c, "echo $WEB_URL > url.txt"]
          env:
            WEB_URL: ${workloads.web.url}
      """;

  protected Engine engine;

  @BeforeEach
  void writeProject() throws IOException, TimeoutException {
    String os = System.getProperty("os.name").toLowerCase();
    String arch = System.getProperty("os.arch");
    Files.writeString(project.resolve("cloudeko.yaml"), CONFIG.formatted(os.startsWith("windows") ? "windows" : os,
        switch (arch) {
          case "amd64", "x86_64" -> "x64";
          case "aarch64" -> "arm64";
          default -> arch;
        }));
    Files.writeString(project.resolve("dev.vars.yaml"), "java: " + JAVA + "\n");
    Files.createDirectories(project.resolve("app"));
    Files.writeString(project.resolve("app/Server.java"), SERVER);
    Files.createDirectories(project.resolve("build"));
    Files.writeString(project.resolve("build/VERSION"), "1.0\n");
    engine = deploy();
  }

  protected Engine deploy() throws TimeoutException {
    Engine deployed = Engine.create(new EngineOptions().setProjectFolder(project.toString()).setDataFolder(data
        .toString()).setSupervisorSocket(socket("supervisor")).setArtifactsSocket(socket("artifacts")).setKmsSocket(
            socket("kms")));
    vertx.deployVerticle(deployed).await(TIMEOUT);
    return deployed;
  }

  protected Environment dev() {
    return engine.getApplication().environment("dev");
  }

  protected void setToken(String value) throws TimeoutException {
    dev().secrets().set("token", Buffer.buffer(value)).await(TIMEOUT);
  }

  protected String get(String url) throws TimeoutException {
    return vertx.createHttpClient().request(new RequestOptions().setAbsoluteURI(url)).compose(request -> request
        .send()).compose(response -> response.body()).await(TIMEOUT).toString();
  }
}
