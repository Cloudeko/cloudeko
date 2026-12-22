package dev.cloudeko.model;

import java.util.Map;
import java.util.Set;

/**
 * A set of targets: the values that each named label may take. It is the {@code when} of a select entry or a resource.
 *
 * @param labels each named label, with the values it matches
 */
public record Selector(Map<String, Set<String>> labels, Location location) {

  public Selector(Map<String, Set<String>> labels) {
    this(labels, null);
  }

  /**
   * Returns whether the target has a listed value for every label this selector names.
   *
   * @param target the value for each label
   */
  public boolean matches(Map<String, String> target) {
    return labels.entrySet().stream().allMatch(entry -> target.containsKey(entry.getKey()) && entry.getValue().contains(
        target.get(entry.getKey())));
  }

  /**
   * Returns whether this selector names every label that the other names, and at least one more.
   */
  public boolean isMoreSpecificThan(Selector other) {
    return labels.size() > other.labels.size() && labels.keySet().containsAll(other.labels.keySet());
  }
}
