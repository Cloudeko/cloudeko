package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * A ready check that passes once an HTTP {@code GET} request to a URL returns a 2xx status:
 * {@code ready: {http: <URL>}}.
 */
public record HttpReadyCheck(Value<String> url) implements ReadyCheck {

  @Override
  public List<Value<?>> getValues() {
    return List.of(url);
  }
}
