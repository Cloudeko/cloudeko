package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * How long a stop waits for a workload to exit, such as {@code 10s}: the YAML key {@code stop}.
 */
public record StopTimeout(Value<String> duration) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(duration);
  }
}
