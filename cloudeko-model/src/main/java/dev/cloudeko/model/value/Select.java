package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Selector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A value that differs by target. For a target, it has the value of the most specific entry that matches, or the
 * default when none matches. It is an error when no entry matches and there is no default, and when two entries match
 * and neither is more specific.
 */
public final class Select<T> implements Value<T> {

  private final List<Entry<T>> entries = new ArrayList<>();
  private final Location location;
  private Value<T> fallback;

  public Select() {
    this(null);
  }

  public Select(Location location) {
    this.location = location;
  }

  /**
   * Adds an entry.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Select<T> when(Selector when, T value) {
    return when(when, new Literal<>(value));
  }

  /**
   * Adds an entry.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Select<T> when(Selector when, Value<T> value) {
    entries.add(new Entry<>(when, value));
    return this;
  }

  /**
   * Sets the value for a target that no entry matches.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Select<T> setDefault(T fallback) {
    return setDefault(new Literal<>(fallback));
  }

  /**
   * Sets the value for a target that no entry matches.
   *
   * @return a reference to this, so the API can be used fluently
   */
  public Select<T> setDefault(Value<T> fallback) {
    this.fallback = fallback;
    return this;
  }

  public List<Entry<T>> getEntries() {
    return Collections.unmodifiableList(entries);
  }

  /**
   * @return the value for a target that no entry matches, or {@code null} when there is no default
   */
  public Value<T> getDefault() {
    return fallback;
  }

  @Override
  public Location getLocation() {
    return location;
  }

  public record Entry<T>(Selector when, Value<T> value) {
  }
}
