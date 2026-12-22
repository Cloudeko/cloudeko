package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A map of values, in the order they were put.
 */
public final class ValueMap<T> implements Value<Map<String, T>> {

  private final Map<String, Value<? extends T>> entries = new LinkedHashMap<>();
  private final Location location;

  public ValueMap() {
    this(null);
  }

  public ValueMap(Location location) {
    this.location = location;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ValueMap<T> put(String key, T value) {
    return put(key, new Literal<>(value));
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ValueMap<T> put(String key, Value<? extends T> value) {
    entries.put(key, value);
    return this;
  }

  public Map<String, Value<? extends T>> getEntries() {
    return Collections.unmodifiableMap(entries);
  }

  @Override
  public Location getLocation() {
    return location;
  }
}
