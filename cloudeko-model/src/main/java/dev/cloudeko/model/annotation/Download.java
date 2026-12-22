package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * The URL that an artifact downloads: the YAML key {@code url}.
 */
public record Download(Value<String> url) implements Annotation {

  @Override
  public List<Value<?>> getValues() {
    return List.of(url);
  }
}
