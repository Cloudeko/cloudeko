package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.ApplyResult;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.plan.internal.PlannedChanges;
import io.vertx.core.Future;
import java.util.List;

final class PlanImpl implements Plan {

  private final EnvironmentImpl environment;
  private final PlannedChanges changes;

  PlanImpl(EnvironmentImpl environment, PlannedChanges changes) {
    this.environment = environment;
    this.changes = changes;
  }

  @Override
  public List<Change> getChanges() {
    return changes.changes().stream().map(change -> new Change(change.change().toJson())).toList();
  }

  @Override
  public boolean isEmpty() {
    return changes.changes().isEmpty();
  }

  @Override
  public Future<ApplyResult> apply() {
    return environment.apply(changes);
  }
}
