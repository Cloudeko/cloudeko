package dev.cloudeko.runtime.supervisor.impl;

import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import dev.cloudeko.supervisor.api.v1.LogEntry;
import dev.cloudeko.supervisor.api.v1.TailLogsRequest;
import dev.cloudeko.supervisor.api.v1.TailLogsResponse;
import io.vertx.core.AsyncResult;
import io.vertx.core.Handler;
import io.vertx.core.streams.ReadStream;
import io.vertx.grpc.client.GrpcClientRequest;
import io.vertx.grpc.client.GrpcClientResponse;
import java.time.Instant;

final class LogLineStream implements ReadStream<LogLine> {

  private final String workload;
  private final GrpcClientRequest<TailLogsRequest, TailLogsResponse> call;
  private GrpcClientResponse<TailLogsRequest, TailLogsResponse> responses;
  private Handler<LogLine> handler;
  private Handler<Void> endHandler;
  private Handler<Throwable> exceptionHandler;
  private Throwable failure;
  private boolean isPaused;
  private boolean isClosed;
  private long demand;

  LogLineStream(String workload, GrpcClientRequest<TailLogsRequest, TailLogsResponse> call) {
    this.workload = workload;
    this.call = call;
  }

  synchronized void receive(AsyncResult<GrpcClientResponse<TailLogsRequest, TailLogsResponse>> result) {
    if (isClosed) {
      return;
    }
    if (result.failed()) {
      failure = result.cause();
      if (exceptionHandler != null) {
        exceptionHandler.handle(failure);
      }
      return;
    }
    responses = result.result();
    responses.exceptionHandler(exceptionHandler);
    responses.endHandler(endHandler);
    if (isPaused || handler == null) {
      responses.pause();
      responses.fetch(demand);
    }
    if (handler != null) {
      responses.handler(this::deliver);
    }
  }

  @Override
  public synchronized LogLineStream handler(Handler<LogLine> handler) {
    this.handler = handler;
    if (handler == null) {
      isClosed = true;
      if (responses != null) {
        responses.handler(null);
      }
      call.cancel();
    } else if (responses != null) {
      responses.handler(this::deliver);
      if (!isPaused) {
        responses.resume();
      }
    }
    return this;
  }

  @Override
  public synchronized LogLineStream exceptionHandler(Handler<Throwable> handler) {
    exceptionHandler = handler;
    if (responses != null) {
      responses.exceptionHandler(handler);
    } else if (failure != null && handler != null) {
      handler.handle(failure);
    }
    return this;
  }

  @Override
  public synchronized LogLineStream pause() {
    isPaused = true;
    if (responses != null) {
      responses.pause();
    }
    return this;
  }

  @Override
  public synchronized LogLineStream resume() {
    isPaused = false;
    if (responses != null && handler != null) {
      responses.resume();
    }
    return this;
  }

  @Override
  public synchronized LogLineStream fetch(long amount) {
    demand += amount;
    if (responses != null) {
      responses.fetch(amount);
    }
    return this;
  }

  @Override
  public synchronized LogLineStream endHandler(Handler<Void> endHandler) {
    this.endHandler = endHandler;
    if (responses != null) {
      responses.endHandler(endHandler);
    }
    return this;
  }

  private void deliver(TailLogsResponse response) {
    if (response.hasEntry()) {
      LogEntry entry = response.getEntry();
      handler.handle(new LogLine().setWorkload(workload)
          .setStream(entry.getStream() == dev.cloudeko.supervisor.api.v1.LogStream.LOG_STREAM_STDERR
              ? LogStream.STDERR
              : LogStream.STDOUT)
          .setTime(Instant.ofEpochSecond(entry.getTime().getSeconds(), entry.getTime().getNanos()))
          .setText(entry.getData().toStringUtf8()));
    }
  }
}
