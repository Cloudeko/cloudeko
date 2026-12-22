package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;

/**
 * A fixed value: text, a number, a boolean, or a list or map of them. A literal is never {@code null}, and creating
 * one with {@code null} throws {@link IllegalArgumentException}.
 */
public final class Literal<T> implements Value<T> {

  private final T value;
  private final Location location;

  public Literal(T value) {
    this(value, null);
  }

  public Literal(T value, Location location) {
    if (value == null) {
      throw new IllegalArgumentException("A literal has no value.");
    }
    this.value = value;
    this.location = location;
  }

  public T getValue() {
    return value;
  }

  @Override
  public Location getLocation() {
    return location;
  }
}
