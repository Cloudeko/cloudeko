package dev.cloudeko.cli.output;

import dev.cloudeko.orchestrator.WorkloadOutput;
import dev.cloudeko.runtime.workload.LogLine;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.streams.ReadStream;

public final class LogTail {

  private final WorkloadOutput output;

  public LogTail(WorkloadOutput output) {
    this.output = output;
  }

  public Future<ReadStream<LogLine>> follow(int lines, Handler<LogLine> handler) {
    Future<ReadStream<LogLine>> stream = output.stream();
    return stream.compose(opened -> {
      opened.pause();
      return output.last(lines);
    }).compose(last -> {
      last.forEach(handler::handle);
      return Future.succeededFuture(stream.result().handler(handler));
    });
  }
}
