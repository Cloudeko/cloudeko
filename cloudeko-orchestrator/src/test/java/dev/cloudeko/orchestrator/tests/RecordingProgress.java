package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.orchestrator.Progress;
import io.vertx.core.Handler;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class RecordingProgress implements Handler<Progress> {

  private final List<Progress> events = new CopyOnWriteArrayList<>();

  public List<Progress> getEvents() {
    return events;
  }

  public List<String> getCalls() {
    return events.stream().map(this::describe).toList();
  }

  @Override
  public void handle(Progress progress) {
    events.add(progress);
  }

  private String describe(Progress progress) {
    return switch (progress) {
      case Progress.PlanStarted started -> "plan started " + started.environment();
      case Progress.ResourcePlanning planning -> "planning " + planning.address();
      case Progress.ResourcePlanned planned -> "planned " + planned.address() + (planned.change() == null ? ""
          : " " + planned.change().getAction());
      case Progress.PlanFinished finished -> "plan finished " + finished.plan().getChanges().size();
      case Progress.ChangeStarted started -> "change started " + started.change().getAddress() + " " + started.change()
          .getAction();
      case Progress.ChangeFinished finished -> "change finished " + finished.change().getAddress() + (finished
          .failure() == null ? "" : ": " + finished.failure().getMessage());
      case Progress.ApplyFinished finished -> "apply finished " + finished.result().getChanges().size();
      case Progress.OperationFailed failed -> "failed: " + failed.failure().getMessage();
    };
  }
}
