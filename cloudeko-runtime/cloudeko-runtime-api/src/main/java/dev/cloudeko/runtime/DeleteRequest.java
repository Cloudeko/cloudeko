package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;

/**
 * A request to delete a resource. When the resource is destroyed, its provider also deletes what it keeps for the
 * resource in the data folder. A resource that is replaced, restarted, or only stopped keeps that data.
 *
 * @param <A> the status of a resource
 */
public final class DeleteRequest<A> {

  private ResourceAddress address;
  private A prior;
  private boolean isDestroyed;

  public ResourceAddress getAddress() {
    return address;
  }

  public DeleteRequest<A> setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the status of the resource in the state
   */
  public A getPrior() {
    return prior;
  }

  public DeleteRequest<A> setPrior(A prior) {
    this.prior = prior;
    return this;
  }

  /**
   * @return {@code true} when the resource is deleted for good, and {@code false} when it is deleted to start again
   * or only stopped
   */
  public boolean isDestroyed() {
    return isDestroyed;
  }

  public DeleteRequest<A> setDestroyed(boolean isDestroyed) {
    this.isDestroyed = isDestroyed;
    return this;
  }
}
