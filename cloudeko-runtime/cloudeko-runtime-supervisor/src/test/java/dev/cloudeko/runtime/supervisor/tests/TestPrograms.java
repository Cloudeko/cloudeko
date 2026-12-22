package dev.cloudeko.runtime.supervisor.tests;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;

final class TestPrograms {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
  private static final String FOREVER = "0";
  private static final String TWO_SECONDS = "2";

  private final String server;

  TestPrograms() throws URISyntaxException {
    server = Path.of(TestPrograms.class.getResource("/programs/Server.java").toURI()).toString();
  }

  int findFreePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    }
  }

  List<String> getHttpServer(int port, int status) {
    return List.of(JAVA, server, "http", String.valueOf(port), String.valueOf(status), FOREVER);
  }

  List<String> getHttpServerThatExitsWithCode3(int port, int status) {
    return List.of(JAVA, server, "http", String.valueOf(port), String.valueOf(status), TWO_SECONDS);
  }

  List<String> getTcpServer(int port) {
    return List.of(JAVA, server, "tcp", String.valueOf(port), FOREVER);
  }

  List<String> getSocketServer(String path) {
    return List.of(JAVA, server, "socket", path, FOREVER);
  }
}
