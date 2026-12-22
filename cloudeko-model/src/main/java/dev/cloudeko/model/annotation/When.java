package dev.cloudeko.model.annotation;

import dev.cloudeko.model.Selector;
import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The targets that a resource exists for, which a selector matches: the YAML key {@code when}. A resource without one
 * exists for every target.
 */
public record When(Selector selector) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of();
  }
}
