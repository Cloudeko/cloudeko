package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * An environment variable for a workload or a build: an entry in the YAML key {@code env}.
 */
public record EnvironmentVariable(String name, Value<String> value) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(value);
  }
}
