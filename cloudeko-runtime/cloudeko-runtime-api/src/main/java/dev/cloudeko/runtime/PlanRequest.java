package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;
import java.util.Map;
import java.util.Set;

/**
 * A request to plan the change of one resource.
 *
 * @param <K> the specification of a resource
 * @param <A> the status of a resource
 */
public final class PlanRequest<K, A> {

  private ResourceAddress address;
  private A prior;
  private K specification;
  private Map<String, String> keyDigests = Map.of();
  private Set<String> changedKeys;

  public ResourceAddress getAddress() {
    return address;
  }

  public PlanRequest<K, A> setAddress(ResourceAddress address) {
    this.address = address;
    return this;
  }

  /**
   * @return the status of the resource as it is, or {@code null} when it does not exist
   */
  public A getPrior() {
    return prior;
  }

  public PlanRequest<K, A> setPrior(A prior) {
    this.prior = prior;
    return this;
  }

  /**
   * @return the evaluated keys, without the keys that are not known before the apply
   */
  public K getSpecification() {
    return specification;
  }

  public PlanRequest<K, A> setSpecification(K specification) {
    this.specification = specification;
    return this;
  }

  /**
   * @return the keys that changed since the last apply or are not known yet, and every key of a new resource
   */
  public Set<String> getChangedKeys() {
    return changedKeys;
  }

  public PlanRequest<K, A> setChangedKeys(Set<String> changedKeys) {
    this.changedKeys = changedKeys;
    return this;
  }

  /**
   * @return the HMAC-SHA256 of each known key, which changes with its value and with the content of each resource it
   * reads
   */
  public Map<String, String> getKeyDigests() {
    return keyDigests;
  }

  public PlanRequest<K, A> setKeyDigests(Map<String, String> keyDigests) {
    this.keyDigests = keyDigests;
    return this;
  }
}
