package dev.cloudeko.model.annotation;

import dev.cloudeko.model.value.Value;
import java.util.List;

/**
 * A ready check that passes once a TCP address accepts a connection: {@code ready: {tcp: <HOST>:<PORT>}}.
 */
public record TcpReadyCheck(Value<String> address) implements ReadyCheck {

  @Override
  public List<Value<?>> getValues() {
    return List.of(address);
  }
}
