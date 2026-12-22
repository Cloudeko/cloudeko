package dev.cloudeko.runtime;

/**
 * The status of one resource as its provider reads it.
 *
 * @param <A> the status of a resource
 */
public final class ReadResponse<A> {

  private A status;

  /**
   * @return the current status of the resource, or {@code null} when it does not exist
   */
  public A getStatus() {
    return status;
  }

  public ReadResponse<A> setStatus(A status) {
    this.status = status;
    return this;
  }
}
