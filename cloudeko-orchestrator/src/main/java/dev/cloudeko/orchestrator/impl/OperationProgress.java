package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.orchestrator.Progress;
import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.internal.ContextInternal;
import java.time.Duration;
import java.util.List;
import java.util.function.BiFunction;

final class OperationProgress implements Handler<Progress> {

  private final ContextInternal context;
  private final List<Handler<Progress>> handlers;
  private final long start = System.nanoTime();

  OperationProgress(ContextInternal context, List<Handler<Progress>> handlers) {
    this.context = context;
    this.handlers = List.copyOf(handlers);
  }

  @Override
  public void handle(Progress progress) {
    for (Handler<Progress> handler : handlers) {
      try {
        handler.handle(progress);
      } catch (RuntimeException e) {
        context.reportException(e);
      }
    }
  }

  <T> Future<T> finish(AsyncResult<T> result, BiFunction<T, Duration, Progress> finished) {
    if (result.failed()) {
      return fail(result.cause());
    }
    handle(finished.apply(result.result(), Duration.ofNanos(System.nanoTime() - start)));
    return Future.succeededFuture(result.result());
  }

  <T> Future<T> fail(Throwable cause) {
    handle(new Progress.OperationFailed(cause, Duration.ofNanos(System.nanoTime() - start)));
    return Future.failedFuture(cause);
  }
}
