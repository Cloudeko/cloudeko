package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.LogLine;
import dev.cloudeko.engine.LogStream;
import dev.cloudeko.supervisor.api.v1.LogEntry;
import dev.cloudeko.supervisor.api.v1.TailLogsResponse;
import io.vertx.core.Handler;
import io.vertx.core.streams.ReadStream;
import java.time.Instant;

/**
 * The lines of a workload, from a tail of its journal in the supervisor. A gap in the journal is left out.
 */
final class LogLineStream implements ReadStream<LogLine> {

  private final String workload;
  private final ReadStream<TailLogsResponse> responses;

  LogLineStream(String workload, ReadStream<TailLogsResponse> responses) {
    this.workload = workload;
    this.responses = responses;
  }

  @Override
  public LogLineStream handler(Handler<LogLine> handler) {
    responses.handler(handler == null ? null : response -> {
      if (response.hasEntry()) {
        LogEntry entry = response.getEntry();
        handler.handle(new LogLine().setWorkload(workload).setStream(entry
            .getStream() == dev.cloudeko.supervisor.api.v1.LogStream.LOG_STREAM_STDERR ? LogStream.STDERR
                : LogStream.STDOUT)
            .setTime(Instant.ofEpochSecond(entry.getTime().getSeconds(), entry.getTime()
                .getNanos()))
            .setText(entry.getData().toStringUtf8()));
      }
    });
    return this;
  }

  @Override
  public LogLineStream exceptionHandler(Handler<Throwable> handler) {
    responses.exceptionHandler(handler);
    return this;
  }

  @Override
  public LogLineStream pause() {
    responses.pause();
    return this;
  }

  @Override
  public LogLineStream resume() {
    responses.resume();
    return this;
  }

  @Override
  public LogLineStream fetch(long amount) {
    responses.fetch(amount);
    return this;
  }

  @Override
  public LogLineStream endHandler(Handler<Void> endHandler) {
    responses.endHandler(endHandler);
    return this;
  }
}
