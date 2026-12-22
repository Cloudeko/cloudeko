package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The globs for the files that a build makes, relative to its folder: the YAML key {@code outputs}.
 */
public record BuildOutputs(Value<List<String>> globs) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(globs);
  }
}
