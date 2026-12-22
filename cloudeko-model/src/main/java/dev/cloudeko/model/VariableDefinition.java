package dev.cloudeko.model;

import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.VariableReference;

/**
 * A project variable with a text value. An environment sets its value, or the default applies.
 *
 * @param defaultValue its value when an environment gives none, or {@code null} when there is no default
 * @param description its purpose, or {@code null}
 * @param location where it was written, or {@code null} when it was built in code
 */
public record VariableDefinition(String name, Value<?> defaultValue, String description, Location location) {

  public VariableDefinition(String name, Value<?> defaultValue, String description) {
    this(name, defaultValue, description, null);
  }

  public VariableDefinition(String name, String defaultValue) {
    this(name, new Literal<>(defaultValue), null, null);
  }

  /**
   * @return a reference to its value
   */
  public VariableReference getReference() {
    return new VariableReference(name);
  }
}
