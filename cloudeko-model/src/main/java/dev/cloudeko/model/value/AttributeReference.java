package dev.cloudeko.model.value;

import dev.cloudeko.model.ResourceAddress;

/**
 * An attribute of another resource, such as the {@code data} of {@code workloads.state}. The resource that reads it
 * comes after the resource it names. A resource that reads its own attribute this way makes a cycle, so it uses a
 * {@link SelfReference} instead.
 *
 * @param address the resource address, such as {@code workloads.state}
 */
public record AttributeReference<T>(ResourceAddress address, String attribute, ValueType type) implements
    Reference<T> {

  /**
   * @return the resource address
   */
  public ResourceAddress getAddress() {
    return address;
  }

  @Override
  public ValueType getType() {
    return type;
  }

  @Override
  public String toString() {
    return address + "." + attribute;
  }
}
