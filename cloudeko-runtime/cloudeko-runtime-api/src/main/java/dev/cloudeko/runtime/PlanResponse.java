package dev.cloudeko.runtime;

import dev.cloudeko.plan.ChangeAction;

/**
 * The planned change of one resource.
 *
 * @param <A> the status of a resource
 */
public final class PlanResponse<A> {

  private ChangeAction action;
  private A status;

  /**
   * @return {@code CREATE} when the resource does not exist, else {@code UPDATE}, {@code REPLACE}, or {@code null} when
   * nothing changes
   */
  public ChangeAction getAction() {
    return action;
  }

  public PlanResponse<A> setAction(ChangeAction action) {
    this.action = action;
    return this;
  }

  /**
   * @return the status known before the apply, such as a folder or a port: all of it when nothing changes, and
   * {@code null} when nothing is known yet
   */
  public A getStatus() {
    return status;
  }

  public PlanResponse<A> setStatus(A status) {
    this.status = status;
    return this;
  }
}
