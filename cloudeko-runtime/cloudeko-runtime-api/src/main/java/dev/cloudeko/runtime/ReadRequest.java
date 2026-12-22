package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;

/**
 * A request to read one resource.
 *
 * @param <A> the status of a resource
 */
public final class ReadRequest<A> {

  private ResourceAddress address;
  private A prior;

  public ResourceAddress getAddress() {
    return address;
  }

  public ReadRequest<A> setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the status of the resource in the state
   */
  public A getPrior() {
    return prior;
  }

  public ReadRequest<A> setPrior(A prior) {
    this.prior = prior;
    return this;
  }
}
