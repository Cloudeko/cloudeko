package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * A ready check that passes once a Unix domain socket accepts a connection: {@code ready: {socket: <PATH>}}.
 */
public record SocketReadyCheck(Value<String> path) implements ReadyCheck {

  @Override
  public List<Value<?>> getValues() {
    return List.of(path);
  }
}
