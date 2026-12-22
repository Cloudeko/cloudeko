package dev.cloudeko.it.workload;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeoutException;

final class ChainProject {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            byte[] body = System.getenv("GREETING").getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
          server.start();
        }
      }
      """;

  private static final String CONFIG = """
      name: chain
      version: 1.0.0
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
        base-port: {type: string}
        middle-port: {type: string}
        top-port: {type: string}
        base-greeting: {type: string}
        top-greeting: {type: string}
      artifacts:
        app: {path: app}
      workloads:
        base:
          run: always
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env: {PORT: "${var.base-port}", GREETING: "${var.base-greeting}"}
          ready: {http: "http://127.0.0.1:${var.base-port}/"}
        middle:
          run: always
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env: {PORT: "${var.middle-port}", GREETING: middle, BASE_DATA: "${workloads.base.data}"}
          ready: {tcp: "127.0.0.1:${var.middle-port}"}
        top:
          run: always
          wait_for: [workloads.middle]
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env: {PORT: "${var.top-port}", GREETING: "${var.top-greeting}"}
          ready: {http: "http://127.0.0.1:${var.top-port}/"}
        report:
          run: once
          wait_for: [workloads.base]
          command: [/bin/sh, -c, "echo ran >> runs.txt"]
      """;

  private final HttpClient client = HttpClient.newHttpClient();
  private final ProjectFolder folder;
  private final String ports;

  ChainProject(ProjectFolder folder) throws IOException {
    this.folder = folder;
    try (ServerSocket base = new ServerSocket(0);
        ServerSocket middle = new ServerSocket(0);
        ServerSocket top = new ServerSocket(0)) {
      ports = "base-port: " + base.getLocalPort() + "\nmiddle-port: " + middle.getLocalPort() + "\ntop-port: " + top
          .getLocalPort() + "\n";
    }
    folder.config(CONFIG).file("app/Server.java", SERVER);
    setGreetings("base", "top");
  }

  ChainProject setGreetings(String base, String top) {
    folder.file("dev.vars.yaml", "java: " + JAVA + "\n" + ports + "base-greeting: " + base + "\ntop-greeting: " + top
        + "\n");
    return this;
  }

  long findPid(Environment dev, String workload) throws TimeoutException {
    return dev.workload(workload).status().await(TIMEOUT).getPid();
  }

  Instant findStart(Environment dev, String workload) throws TimeoutException {
    return ProcessHandle.of(findPid(dev, workload)).orElseThrow().info().startInstant().orElseThrow();
  }

  long readStatePid(String workload) {
    return folder.state("dev").getJsonObject("resources").getJsonObject("workloads." + workload).getJsonObject(
        "attributes").getLong("pid");
  }

  String get(String workload) throws IOException, InterruptedException {
    String port = ports.lines().filter(line -> line.startsWith(workload + "-port: ")).findFirst().orElseThrow()
        .substring(workload.length() + 7);
    return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/")).build(),
        HttpResponse.BodyHandlers.ofString()).body();
  }

  Path getState() {
    return folder.getDataFolder().resolve("environments/dev/state.json");
  }

  Path getRuns() {
    return folder.getDataFolder().resolve("environments/dev/workloads/report/runs.txt");
  }
}
