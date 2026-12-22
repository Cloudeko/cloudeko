package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The folders put before {@code PATH} for the command that a workload or a build runs: the YAML key {@code path}.
 */
public record SearchPath(Value<List<String>> folders) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(folders);
  }
}
