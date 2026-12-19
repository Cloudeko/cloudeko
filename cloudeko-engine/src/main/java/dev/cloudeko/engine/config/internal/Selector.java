package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.Target;
import java.util.Map;
import java.util.Set;

/**
 * The {@code when} of a select entry, or a {@code compatible_with}: the values that each label it names may take.
 */
public record Selector(Map<String, Set<String>> valuesByLabel, Location location) {

  /**
   * Returns whether the target has one of the values of every label this selector names.
   */
  public boolean matches(Target target) {
    for (Map.Entry<String, Set<String>> entry : valuesByLabel.entrySet()) {
      String value = target.getLabels().get(entry.getKey());
      if (value == null || !entry.getValue().contains(value)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns whether this selector names every label that the other names, and more.
   */
  public boolean isMoreSpecificThan(Selector other) {
    return valuesByLabel.size() > other.valuesByLabel.size()
        && valuesByLabel.keySet().containsAll(other.valuesByLabel.keySet());
  }

  /**
   * Fails on a label or a value that the labels do not declare.
   *
   * @param labels each label's values, with {@code env} and the names of the environments
   */
  public void checkLabels(Map<String, Set<String>> labels) {
    valuesByLabel.forEach((label, values) -> {
      Set<String> declared = labels.get(label);
      if (declared == null) {
        throw new ConfigException(location, "the label " + label + " is not declared in labels.");
      }
      for (String value : values) {
        if (!declared.contains(value)) {
          throw new ConfigException(location, "the label " + label + " has no value " + value + ", only "
              + String.join(", ", declared) + ".");
        }
      }
    });
  }
}
