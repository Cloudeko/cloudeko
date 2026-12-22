package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The project file or folder that an artifact is made from: the YAML key {@code path}.
 */
public record ProjectPath(Value<String> path) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(path);
  }
}
