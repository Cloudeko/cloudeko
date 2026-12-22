package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The program that a workload or a build runs, and its arguments: the YAML key {@code command}.
 */
public record Command(Value<List<String>> arguments) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(arguments);
  }
}
