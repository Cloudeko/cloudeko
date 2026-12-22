package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The folder a workload or a build runs in: the YAML key {@code dir}.
 */
public record WorkingDirectory(Value<String> path) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(path);
  }
}
