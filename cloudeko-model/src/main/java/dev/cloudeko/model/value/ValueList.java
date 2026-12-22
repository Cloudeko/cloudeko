package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A list of values.
 */
public final class ValueList<T> implements Value<List<T>> {

  private final List<Value<? extends T>> items = new ArrayList<>();
  private final Location location;

  public ValueList() {
    this(null);
  }

  public ValueList(Location location) {
    this.location = location;
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ValueList<T> add(T item) {
    return add(new Literal<>(item));
  }

  /**
   * @return a reference to this, so the API can be used fluently
   */
  public ValueList<T> add(Value<? extends T> item) {
    items.add(item);
    return this;
  }

  public List<Value<? extends T>> getItems() {
    return Collections.unmodifiableList(items);
  }

  @Override
  public Location getLocation() {
    return location;
  }
}
