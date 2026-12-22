package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * How long an apply waits for the {@link ReadyCheck} of a workload to pass, such as {@code 60s}: the YAML key
 * {@code ready.timeout}.
 */
public record ReadyTimeout(Value<String> duration) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(duration);
  }
}
