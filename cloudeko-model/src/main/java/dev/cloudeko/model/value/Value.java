package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;

import java.util.List;

/**
 * The value of a key, or part of one.
 *
 * @param <T> what it evaluates to
 */
public sealed interface Value<T> permits Literal, Text, Reference, ValueList, ValueMap, Select {

  /**
   * @return where it was written, or {@code null} when it was built in code
   */
  Location getLocation();

  /**
   * Appends text to this value.
   *
   * @return the text of this value followed by the given text
   */
  default Text concat(String text) {
    return new Text(List.of(this, new Literal<>(text)), null);
  }

  /**
   * Appends another value to this value, as text.
   *
   * @return the text of this value followed by the text of the other
   */
  default Text concat(Value<?> value) {
    return new Text(List.of(this, value), null);
  }
}
