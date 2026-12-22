package dev.cloudeko.model.value;

/**
 * The value of a label, such as {@code env}, in the target that is planned.
 */
public record TargetReference(String label) implements Reference<String> {

  @Override
  public ValueType getType() {
    return ValueType.TEXT;
  }

  @Override
  public String toString() {
    return "target." + label;
  }
}
