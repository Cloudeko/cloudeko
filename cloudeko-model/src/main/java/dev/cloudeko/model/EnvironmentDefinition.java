package dev.cloudeko.model;

import dev.cloudeko.model.value.Value;
import java.util.Map;

/**
 * An environment of a project, with the variable values it sets.
 *
 * @param location where it was written, or {@code null} when it was built in code
 */
public record EnvironmentDefinition(String name, EnvironmentMode mode, Map<String, Value<?>> values,
    Location location) {

  public EnvironmentDefinition(String name, EnvironmentMode mode, Map<String, Value<?>> values) {
    this(name, mode, values, null);
  }
}
