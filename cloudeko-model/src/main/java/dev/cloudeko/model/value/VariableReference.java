package dev.cloudeko.model.value;

/**
 * The value of a variable in the environment that is planned. A variable is always text.
 */
public record VariableReference(String name) implements Reference<String> {

  @Override
  public ValueType getType() {
    return ValueType.TEXT;
  }

  @Override
  public String toString() {
    return "var." + name;
  }
}
