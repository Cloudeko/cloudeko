package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The number of leading folders that an artifact drops from its archive: the YAML key {@code strip}.
 */
public record Strip(Value<Integer> levels) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(levels);
  }
}
