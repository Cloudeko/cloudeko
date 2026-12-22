package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;
import java.util.Set;

/**
 * A request to lock the downloads of a resource in {@code cloudeko.lock}, with its keys evaluated for one target.
 *
 * @param <K> the specification of a resource
 */
public final class LockRequest<K> {

  private ResourceAddress address;
  private K specification;
  private Set<String> unknownKeys;

  public ResourceAddress getAddress() {
    return address;
  }

  public LockRequest<K> setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the evaluated keys, without the keys that read other resources
   */
  public K getSpecification() {
    return specification;
  }

  public LockRequest<K> setSpecification(K specification) {
    this.specification = specification;
    return this;
  }

  /**
   * @return the keys that read other resources, which have no value before the apply
   */
  public Set<String> getUnknownKeys() {
    return unknownKeys;
  }

  public LockRequest<K> setUnknownKeys(Set<String> unknownKeys) {
    this.unknownKeys = unknownKeys;
    return this;
  }
}
