package dev.cloudeko.server.impl;

import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.server.api.v1.Operation;
import dev.cloudeko.server.api.v1.OperationState;
import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

final class OperationRecorder implements Handler<Progress> {

  private final Map<String, Operation> operationsById = new ConcurrentHashMap<>();
  private final AtomicReference<String> running = new AtomicReference<>();

  Operation start(Supplier<Future<ApplyResult>> apply) {
    String id = UUID.randomUUID().toString();
    Operation operation = Operation.newBuilder().setId(id).setState(OperationState.OPERATION_STATE_RUNNING).build();
    operationsById.put(id, operation);
    running.compareAndSet(null, id);
    apply.get().onComplete(result -> finish(id, result));
    return operation;
  }

  Operation get(String id) {
    return operationsById.get(id);
  }

  @Override
  public void handle(Progress progress) {
    String id = running.get();
    if (id == null) {
      return;
    }
    switch (progress) {
      case Progress.ChangeStarted started -> operationsById.computeIfPresent(id, (_, operation) -> operation.toBuilder()
          .setResource(started.change().getAddress().toString())
          .build());
      case Progress.ChangeFinished _ -> operationsById.computeIfPresent(id, (_, operation) -> operation.toBuilder()
          .clearResource()
          .build());
      default -> {
      }
    }
  }

  private void finish(String id, AsyncResult<ApplyResult> result) {
    running.compareAndSet(id, null);
    operationsById.computeIfPresent(id, (_, operation) -> operation.toBuilder()
        .clearResource()
        .setState(result.succeeded() ? OperationState.OPERATION_STATE_SUCCEEDED
            : OperationState.OPERATION_STATE_FAILED)
        .setError(result.succeeded() ? "" : String.valueOf(result.cause().getMessage()))
        .build());
  }
}
