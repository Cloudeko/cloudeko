package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The purpose of a secret: the YAML key {@code description}.
 */
public record Description(Value<String> text) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(text);
  }
}
