package dev.cloudeko.engine.provider.impl;

import com.google.protobuf.Duration;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.json.JsonObject;
import io.vertx.core.net.NetClient;
import io.vertx.core.net.NetSocket;
import io.vertx.core.net.SocketAddress;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * Checks a workload that runs always until it is ready: an HTTP request to a path that answers with a status below 400,
 * a TCP connection to a port, or a connection to a Unix socket. It checks again every 100 ms while the first run of
 * the process goes on. Once that run ends, it stops the process, so that the supervisor does not start it again, and
 * fails.
 */
final class ReadyCheck {

  private static final long INTERVAL_MILLISECONDS = 100;

  private final Vertx vertx;
  private final ProcessServiceGrpcClient supervisor;
  private final HttpClient http;
  private final NetClient net;

  ReadyCheck(Vertx vertx, ProcessServiceGrpcClient supervisor) {
    this.vertx = vertx;
    this.supervisor = supervisor;
    this.http = vertx.createHttpClient();
    this.net = vertx.createNetClient();
  }

  /**
   * @param ready the {@code ready} key, or {@code null} to connect to the first port
   * @param ports each port's number, by name
   * @param workingFolder the folder that a relative socket path is in
   */
  Future<Void> await(String address, String processId, JsonObject ready, JsonObject ports, String workingFolder) {
    Supplier<Future<Void>> check;
    if (ready == null) {
      int port = ports.getInteger(ports.fieldNames().iterator().next());
      check = () -> net.connect(port, "127.0.0.1").compose(NetSocket::close);
    } else if (ready.containsKey("http")) {
      int port = ports.getInteger(ready.getString("port"));
      check = () -> http.request(HttpMethod.GET, port, "127.0.0.1", ready.getString("http")).compose(
          HttpClientRequest::send).compose(
              response -> response.statusCode() < 400 ? response.end()
                  : Future.failedFuture("HTTP status " + response.statusCode()));
    } else if (ready.containsKey("tcp")) {
      int port = ports.getInteger(ready.getString("tcp"));
      check = () -> net.connect(port, "127.0.0.1").compose(NetSocket::close);
    } else {
      String socket = Path.of(workingFolder).resolve(ready.getString("socket")).toString();
      check = () -> net.connect(SocketAddress.domainSocketAddress(socket)).compose(NetSocket::close);
    }
    return poll(address, processId, check);
  }

  private Future<Void> poll(String address, String processId, Supplier<Future<Void>> check) {
    return check.get().recover(_ -> retry(address, processId, check));
  }

  /**
   * Checks again after a while, when the process still runs.
   */
  private Future<Void> retry(String address, String processId, Supplier<Future<Void>> check) {
    return supervisor.listProcesses(ListProcessesRequest.getDefaultInstance()).compose(listed -> {
      Process process = listed.getProcessesList().stream().filter(found -> found.getId().equals(processId))
          .findFirst().orElse(null);
      if (process != null && process.getState() == ProcessState.PROCESS_STATE_RUNNING && process.getRestarts() == 0) {
        return vertx.timer(INTERVAL_MILLISECONDS).<Void> mapEmpty();
      }
      String reason = process == null ? " stopped before it was ready."
          : process.getRestarts() > 0 ? " exited and started again before it was ready."
              : process.hasExitCode() ? " exited with code " + process.getExitCode() + " before it was ready."
                  : " stopped before it was ready.";
      return supervisor.stopProcess(StopProcessRequest.newBuilder().setId(processId).setTimeout(Duration
          .getDefaultInstance()).build()).transform(_ -> Future.failedFuture(new IllegalStateException(
              address
                  + reason)));
    }).compose(_ -> poll(address, processId, check));
  }
}
