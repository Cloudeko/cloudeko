package dev.cloudeko.runtime.supervisor.impl;

import com.google.protobuf.Duration;
import dev.cloudeko.common.Download;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.supervisor.WorkloadReady;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import dev.cloudeko.supervisor.api.v1.ProcessState;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.net.NetClient;
import io.vertx.core.net.NetSocket;
import io.vertx.core.net.SocketAddress;
import java.nio.file.Path;
import java.util.function.Supplier;

final class ReadyCheck {

  private static final long INTERVAL_MILLISECONDS = 100;
  private static final String DEFAULT_TIMEOUT = "60s";

  private final Vertx vertx;
  private final ProcessServiceGrpcClient supervisor;
  private final ProcessStatus processStatus;
  private final Download http;
  private final NetClient netClient;
  private final DurationParser durationParser;

  ReadyCheck(Vertx vertx, ProcessServiceGrpcClient supervisor, ProcessStatus processStatus,
      DurationParser durationParser) {
    this.vertx = vertx;
    this.supervisor = supervisor;
    this.processStatus = processStatus;
    this.durationParser = durationParser;
    this.http = Download.create(vertx);
    this.netClient = vertx.createNetClient();
  }

  Future<Void> await(ResourceAddress address, String processId, WorkloadReady ready, String workingFolder) {
    String timeout = ready.getTimeout() == null ? DEFAULT_TIMEOUT : ready.getTimeout();
    long deadline = System.nanoTime() + durationParser.parse(timeout).toNanos();
    return poll(check(ready, workingFolder), () -> System.nanoTime() - deadline >= 0
        ? stop(address, processId, " was not ready after " + timeout + ": " + describe(ready, workingFolder))
        : processStatus.find(processId).compose(process -> process != null
            && process.getState() == ProcessState.PROCESS_STATE_RUNNING && process.getRestarts() == 0
                ? Future.succeededFuture(true)
                : stop(address, processId, process)))
        .mapEmpty();
  }

  private String describe(WorkloadReady ready, String workingFolder) {
    if (ready.getHttp() != null) {
      return ready.getHttp() + " did not return a 2xx status.";
    }
    return (ready.getTcp() != null ? ready.getTcp() : Path.of(workingFolder).resolve(ready.getSocket()))
        + " did not accept a connection.";
  }

  private Supplier<Future<Void>> check(WorkloadReady ready, String workingFolder) {
    if (ready.getHttp() != null) {
      return () -> http.get(ready.getHttp()).mapEmpty();
    }
    if (ready.getTcp() != null) {
      int colon = ready.getTcp().lastIndexOf(':');
      String host = ready.getTcp().substring(0, colon).replace("[", "").replace("]", "");
      int port = Integer.parseInt(ready.getTcp().substring(colon + 1));
      return () -> netClient.connect(port, host).compose(NetSocket::close);
    }
    SocketAddress socket = SocketAddress.domainSocketAddress(Path.of(workingFolder).resolve(ready.getSocket())
        .toString());
    return () -> netClient.connect(socket).compose(NetSocket::close);
  }

  private Future<Boolean> poll(Supplier<Future<Void>> check, Supplier<Future<Boolean>> canWaitAgain) {
    Future<Boolean> isReady = check.get().map(true).otherwise(false);
    return isReady.compose(ready -> ready ? Future.succeededFuture(false) : canWaitAgain.get())
        .compose(isAgain -> isAgain ? vertx.timer(INTERVAL_MILLISECONDS).map(true) : Future.succeededFuture(false))
        .compose(isAgain -> isAgain ? poll(check, canWaitAgain) : isReady);
  }

  private Future<Boolean> stop(ResourceAddress address, String processId, Process process) {
    return stop(address, processId, process == null ? " stopped before it was ready."
        : process.getRestarts() > 0 ? " exited and started again before it was ready."
            : process.hasExitCode() ? " exited with code " + process.getExitCode() + " before it was ready."
                : " stopped before it was ready.");
  }

  private Future<Boolean> stop(ResourceAddress address, String processId, String reason) {
    return supervisor.stopProcess(StopProcessRequest.newBuilder()
        .setId(processId)
        .setTimeout(Duration.getDefaultInstance())
        .build()).transform(_ -> Future.failedFuture(new IllegalStateException(address + reason)));
  }
}
