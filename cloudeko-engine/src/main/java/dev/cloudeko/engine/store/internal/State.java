package dev.cloudeko.engine.store.internal;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The resources that the applies of an environment made, with the serial of the last write.
 *
 * @param serial 0 before the first apply, and one more with each write
 * @param resourcesByAddress each resource by its address, in the order they were first applied
 */
public record State(long serial, Map<String, ResourceState> resourcesByAddress) {

  /**
   * Returns the next state, with a resource added or changed.
   */
  public State put(String address, ResourceState resource) {
    Map<String, ResourceState> resources = new LinkedHashMap<>(resourcesByAddress);
    resources.put(address, resource);
    return new State(serial + 1, resources);
  }

  /**
   * Returns the next state, without a resource.
   */
  public State remove(String address) {
    Map<String, ResourceState> resources = new LinkedHashMap<>(resourcesByAddress);
    resources.remove(address);
    return new State(serial + 1, resources);
  }
}
