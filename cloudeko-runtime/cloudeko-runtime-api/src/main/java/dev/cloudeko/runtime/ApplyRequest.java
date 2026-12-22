package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;
import java.util.Map;

/**
 * A request to create a resource, or to bring it to its specification.
 *
 * @param <K> the specification of a resource
 * @param <A> the status of a resource
 */
public final class ApplyRequest<K, A> {

  private ResourceAddress address;
  private A prior;
  private K specification;
  private Map<String, String> keyDigests = Map.of();

  public ResourceAddress getAddress() {
    return address;
  }

  public ApplyRequest<K, A> setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the status of the resource before, or {@code null} when it is new
   */
  public A getPrior() {
    return prior;
  }

  public ApplyRequest<K, A> setPrior(A prior) {
    this.prior = prior;
    return this;
  }

  public K getSpecification() {
    return specification;
  }

  public ApplyRequest<K, A> setSpecification(K specification) {
    this.specification = specification;
    return this;
  }

  /**
   * @return the HMAC-SHA256 of each known key, which changes with its value and with the content of each resource it
   * reads
   */
  public Map<String, String> getKeyDigests() {
    return keyDigests;
  }

  public ApplyRequest<K, A> setKeyDigests(Map<String, String> keyDigests) {
    this.keyDigests = keyDigests;
    return this;
  }
}
