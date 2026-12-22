package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Selector;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SelectorValidator {

  private final Map<String, Set<String>> valuesByLabel = new LinkedHashMap<>();

  SelectorValidator(Map<String, List<String>> labels, Set<String> environments) {
    labels.forEach((label, values) -> valuesByLabel.put(label, new LinkedHashSet<>(values)));
    valuesByLabel.put("env", environments);
  }

  Selector check(Node.Mapping when, String name) {
    when.entries().forEach((label, value) -> {
      Set<String> declared = valuesByLabel.get(label);
      if (declared == null) {
        throw new ProjectException(value.location(), name + " names the label " + label
            + ", which labels does not declare.");
      }
      List<Node> items = value instanceof Node.Sequence sequence ? sequence.items() : List.of(value);
      for (Node item : items) {
        String text = item.asText("a value of the label " + label);
        if (!declared.contains(text)) {
          throw new ProjectException(item.location(), name + " names " + text + " for the label " + label
              + ", which takes only " + String.join(", ", declared) + ".");
        }
      }
    });
    return when.toSelector();
  }
}
