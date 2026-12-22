package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;

/**
 * A request to find the files that a resource needs in a bundle, with the resource as the state of a live
 * environment has it.
 *
 * @param <K> the specification of a resource
 * @param <A> the status of a resource
 */
public final class PackRequest<K, A> {

  private ResourceAddress address;
  private K specification;
  private A status;

  public ResourceAddress getAddress() {
    return address;
  }

  public PackRequest<K, A> setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  public K getSpecification() {
    return specification;
  }

  public PackRequest<K, A> setSpecification(K specification) {
    this.specification = specification;
    return this;
  }

  public A getStatus() {
    return status;
  }

  public PackRequest<K, A> setStatus(A status) {
    this.status = status;
    return this;
  }
}
