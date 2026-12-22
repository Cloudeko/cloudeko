package dev.cloudeko.orchestrator;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.codegen.annotations.Nullable;
import java.time.Duration;

/**
 * An event that an environment sends to its progress handlers while it plans and applies. A plan sends
 * {@link PlanStarted}, then {@link ResourcePlanning} and {@link ResourcePlanned} for each resource, and then
 * {@link PlanFinished}. An apply sends {@link ChangeStarted} and {@link ChangeFinished} for each change, and then
 * {@link ApplyFinished}. When a plan, an apply, or a check of a live environment fails, it ends with
 * {@link OperationFailed} instead. The orchestrator measures each duration.
 */
public sealed interface Progress {

  /** Sent when a plan starts, before the environment validates the project and plans any resource. */
  record PlanStarted(String environment) implements Progress {
  }

  /** Sent when the environment starts to plan one resource. */
  record ResourcePlanning(ResourceAddress address) implements Progress {
  }

  /** Sent when the environment planned one resource, with a {@code null} change when the resource has none. */
  record ResourcePlanned(ResourceAddress address, @Nullable ResourceChange change, Duration took)
      implements Progress {
  }

  /** Sent when a plan is complete, with its changes in the order that an apply makes them. */
  record PlanFinished(Plan plan, Duration took) implements Progress {
  }

  /** Sent when an apply starts one change. */
  record ChangeStarted(ResourceChange change) implements Progress {
  }

  /** Sent when an apply made one change or failed to, with a {@code null} failure when it made the change. */
  record ChangeFinished(ResourceChange change, Duration took, @Nullable Throwable failure) implements Progress {
  }

  /** Sent when an apply made every change in its plan. The duration includes the wait for the state's lock. */
  record ApplyFinished(ApplyResult result, Duration took) implements Progress {
  }

  /** Sent when a plan, an apply, or a check of a live environment fails. No event follows it. */
  record OperationFailed(Throwable failure, Duration took) implements Progress {
  }
}
