package dev.cloudeko.engine.config.internal;

/**
 * A name that an expression reads. Its {@code toString} is the name as it is written.
 */
public sealed interface Reference {

  record VariableReference(String name) implements Reference {

    @Override
    public String toString() {
      return "var." + name;
    }
  }

  record TargetReference(String label) implements Reference {

    @Override
    public String toString() {
      return "target." + label;
    }
  }

  /**
   * @param address {@code section.name}
   */
  record ResourceReference(String address, String attribute) implements Reference {

    @Override
    public String toString() {
      return address + "." + attribute;
    }
  }

  record SelfReference(String attribute) implements Reference {

    @Override
    public String toString() {
      return "self." + attribute;
    }
  }
}
