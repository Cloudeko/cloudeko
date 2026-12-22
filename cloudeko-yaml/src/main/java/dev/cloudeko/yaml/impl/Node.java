package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Selector;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

sealed interface Node permits Node.Scalar, Node.Sequence, Node.Mapping, Node.Selection {

  Location location();

  void checkLabels(SelectorValidator labels, String name);

  default Mapping asMapping(String name) {
    if (this instanceof Mapping mapping) {
      return mapping;
    }
    throw new ProjectException(location(), name + " must be a mapping.");
  }

  default Sequence asSequence(String name) {
    if (this instanceof Sequence sequence) {
      return sequence;
    }
    throw new ProjectException(location(), name + " must be a list.");
  }

  default String asText(String name) {
    if (this instanceof Scalar scalar) {
      return scalar.text();
    }
    throw new ProjectException(location(), name + " must be text.");
  }

  record Scalar(String text, Object value, Location location) implements Node {

    @Override
    public void checkLabels(SelectorValidator labels, String name) {
      // A scalar holds no selector.
    }
  }

  record Sequence(List<Node> items, Location location) implements Node {

    @Override
    public void checkLabels(SelectorValidator labels, String name) {
      items.forEach(item -> item.checkLabels(labels, name));
    }
  }

  record Mapping(Map<String, Node> entries, Location location) implements Node {

    @Override
    public void checkLabels(SelectorValidator labels, String name) {
      entries.forEach((key, value) -> value.checkLabels(labels, name + "." + key));
    }

    Node require(String key, String name) {
      Node value = entries.get(key);
      if (value == null) {
        throw new ProjectException(location, name + " has no " + key + ".");
      }
      return value;
    }

    void checkKeys(Set<String> keys, String name) {
      entries.forEach((key, value) -> {
        if (!keys.contains(key)) {
          throw new ProjectException(value.location(), name + " has an unknown key " + key + ".");
        }
      });
    }

    Selector toSelector() {
      Map<String, Set<String>> valuesByLabel = new LinkedHashMap<>();
      entries.forEach((label, value) -> {
        Set<String> values = new LinkedHashSet<>();
        List<Node> items = value instanceof Sequence sequence ? sequence.items() : List.of(value);
        items.forEach(item -> values.add(item.asText("a value of the label " + label)));
        if (values.isEmpty()) {
          throw new ProjectException(value.location(), "the label " + label + " has no value to match.");
        }
        valuesByLabel.put(label, values);
      });
      if (valuesByLabel.isEmpty()) {
        throw new ProjectException(location, "a selector names no label.");
      }
      return new Selector(valuesByLabel, location);
    }
  }

  record Selection(List<Option> options, Node fallback, Location location) implements Node {

    @Override
    public void checkLabels(SelectorValidator labels, String name) {
      options.forEach(option -> {
        labels.check(option.when(), name + ".select");
        option.value().checkLabels(labels, name);
      });
      if (fallback != null) {
        fallback.checkLabels(labels, name);
      }
    }
  }

  record Option(Mapping when, Node value) {
  }
}
