package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * Whether a workload runs {@code always}, and starts again when it exits, or {@code once}: the YAML key {@code run}.
 */
public record RestartPolicy(Value<String> run) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(run);
  }
}
