package dev.cloudeko.runtime;

/**
 * The status of one resource after an apply.
 *
 * @param <A> the status of a resource
 */
public final class ApplyResponse<A> {

  private A status;

  public A getStatus() {
    return status;
  }

  public ApplyResponse<A> setStatus(A status) {
    this.status = status;
    return this;
  }
}
