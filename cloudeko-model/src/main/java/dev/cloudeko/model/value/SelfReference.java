package dev.cloudeko.model.value;

/**
 * An attribute of the resource whose key reads it, such as its own data folder. Unlike an {@link AttributeReference},
 * it does not order the resource after any other.
 */
public record SelfReference<T>(String attribute, ValueType type) implements Reference<T> {

  @Override
  public ValueType getType() {
    return type;
  }

  @Override
  public String toString() {
    return "self." + attribute;
  }
}
