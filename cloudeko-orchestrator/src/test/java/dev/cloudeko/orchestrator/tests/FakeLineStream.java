package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.runtime.workload.LogLine;
import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.streams.ReadStream;
import java.util.List;

final class FakeLineStream implements ReadStream<LogLine> {

  private final Vertx vertx;
  private final List<LogLine> lines;
  private final boolean isFollowed;
  private Handler<Void> endHandler;
  private Handler<LogLine> handler;
  private boolean isClosed;

  FakeLineStream(Vertx vertx, List<LogLine> lines, boolean isFollowed) {
    this.vertx = vertx;
    this.lines = List.copyOf(lines);
    this.isFollowed = isFollowed;
  }

  @Override
  public FakeLineStream handler(Handler<LogLine> handler) {
    this.handler = handler;
    if (handler == null) {
      isClosed = true;
      return this;
    }
    vertx.runOnContext(_ -> {
      lines.forEach(line -> this.handler.handle(line));
      if (!isFollowed && endHandler != null) {
        endHandler.handle(null);
      }
    });
    return this;
  }

  @Override
  public FakeLineStream exceptionHandler(Handler<Throwable> handler) {
    return this;
  }

  @Override
  public FakeLineStream pause() {
    return this;
  }

  @Override
  public FakeLineStream resume() {
    return this;
  }

  @Override
  public FakeLineStream fetch(long amount) {
    return this;
  }

  @Override
  public FakeLineStream endHandler(Handler<Void> endHandler) {
    this.endHandler = endHandler;
    return this;
  }

  boolean isClosed() {
    return isClosed;
  }
}
