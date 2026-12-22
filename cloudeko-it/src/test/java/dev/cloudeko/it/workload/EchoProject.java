package dev.cloudeko.it.workload;

import dev.cloudeko.common.testing.ProjectFolder;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

final class EchoProject {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/out/")) {
              System.out.println(path.substring(5));
            } else if (path.startsWith("/err/")) {
              System.err.println(path.substring(5));
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
          });
          server.start();
          System.out.println("listening");
        }
      }
      """;

  private static final String CONFIG = """
      name: echo
      version: 1.0.0
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
        port: {type: string}
      artifacts:
        app: {path: app}
      workloads:
        echo:
          run: always
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env: {PORT: "${var.port}"}
          ready: {http: "http://127.0.0.1:${var.port}/ready"}
        quiet:
          run: once
          command: [/bin/sh, -c, "true"]
      """;

  private final HttpClient client = HttpClient.newHttpClient();
  private final int port;

  EchoProject(ProjectFolder folder) throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    folder.config(CONFIG).file("app/Server.java", SERVER).file("dev.vars.yaml", "java: " + JAVA + "\nport: \"" + port
        + "\"\n");
  }

  void write(String stream, String text) throws IOException, InterruptedException {
    client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/" + stream + "/" + text)).build(),
        HttpResponse.BodyHandlers.discarding());
  }
}
