package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.Target;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A value as it was written, with where it was written. A mapping whose only key is {@code select} is a
 * {@link Select}.
 */
public sealed interface Node permits Node.Scalar, Node.Sequence, Node.Mapping, Select {

  Location location();

  /**
   * Returns this value with every select replaced by its entry for the target: the most specific entry that matches,
   * or the default when none matches.
   *
   * @param path the name of this value in an error, such as {@code artifacts.java.url}
   * @throws ConfigException when no entry matches and there is no default, or when two entries match and neither is
   * more specific
   */
  Node resolve(Target target, String path);

  /**
   * Returns this value as JSON: a {@link JsonObject}, a {@link JsonArray}, or the value of a scalar.
   *
   * @throws IllegalStateException on a select, which {@link #resolve} replaces first
   */
  Object toJson();

  /**
   * Fails on a selector in this value that names a label or a value that the labels do not declare.
   *
   * @param labels each label's values, with {@code env} and the names of the environments
   */
  void checkLabels(Map<String, Set<String>> labels);

  default Mapping asMapping(String name) {
    if (this instanceof Mapping mapping) {
      return mapping;
    }
    throw new ConfigException(location(), name + " must be a mapping.");
  }

  default Sequence asSequence(String name) {
    if (this instanceof Sequence sequence) {
      return sequence;
    }
    throw new ConfigException(location(), name + " must be a list.");
  }

  /**
   * Returns the value at a JSON pointer, such as {@code /command/1}, or the deepest value on its way that exists.
   */
  default Node find(String pointer) {
    Node node = this;
    for (String token : pointer.isEmpty() ? new String[0] : pointer.substring(1).split("/")) {
      String key = token.replace("~1", "/").replace("~0", "~");
      Node child = switch (node) {
        case Mapping mapping -> mapping.entries().get(key);
        case Sequence sequence when key.matches("\\d+") && Integer.parseInt(key) < sequence.items().size() ->
          sequence.items().get(Integer.parseInt(key));
        default -> null;
      };
      if (child == null) {
        return node;
      }
      node = child;
    }
    return node;
  }

  default String asText(String name) {
    if (this instanceof Scalar scalar) {
      return scalar.text();
    }
    throw new ConfigException(location(), name + " must be text.");
  }

  /**
   * @param text the scalar as it was written
   * @param value the scalar as YAML reads it: a {@code String}, a number or a {@code Boolean}
   */
  record Scalar(String text, Object value, Location location) implements Node {

    @Override
    public Node resolve(Target target, String path) {
      return this;
    }

    @Override
    public Object toJson() {
      return value;
    }

    @Override
    public void checkLabels(Map<String, Set<String>> labels) {
    }
  }

  record Sequence(List<Node> items, Location location) implements Node {

    @Override
    public Node resolve(Target target, String path) {
      List<Node> resolved = new ArrayList<>();
      for (int index = 0; index < items.size(); index++) {
        resolved.add(items.get(index).resolve(target, path + "[" + index + "]"));
      }
      return new Sequence(resolved, location);
    }

    @Override
    public Object toJson() {
      JsonArray array = new JsonArray();
      items.forEach(item -> array.add(item.toJson()));
      return array;
    }

    @Override
    public void checkLabels(Map<String, Set<String>> labels) {
      items.forEach(item -> item.checkLabels(labels));
    }
  }

  record Mapping(Map<String, Node> entries, Location location) implements Node {

    @Override
    public Node resolve(Target target, String path) {
      Map<String, Node> resolved = new LinkedHashMap<>();
      entries.forEach((key, value) -> resolved.put(key, value.resolve(target, path + "." + key)));
      return new Mapping(resolved, location);
    }

    @Override
    public Object toJson() {
      JsonObject object = new JsonObject(new LinkedHashMap<>());
      entries.forEach((key, value) -> object.put(key, value.toJson()));
      return object;
    }

    @Override
    public void checkLabels(Map<String, Set<String>> labels) {
      entries.values().forEach(value -> value.checkLabels(labels));
    }

    public Node require(String key, String name) {
      Node value = entries.get(key);
      if (value == null) {
        throw new ConfigException(location, name + " has no " + key + ".");
      }
      return value;
    }

    public void checkKeys(Set<String> keys, String name) {
      entries.forEach((key, value) -> {
        if (!keys.contains(key)) {
          throw new ConfigException(value.location(), name + " has an unknown key " + key + ".");
        }
      });
    }

    /**
     * Reads this mapping as a selector: each key a label, and each value one value of it or a list of them.
     */
    public Selector toSelector() {
      Map<String, Set<String>> valuesByLabel = new LinkedHashMap<>();
      entries.forEach((label, value) -> {
        Set<String> values = new LinkedHashSet<>();
        List<Node> items = value instanceof Sequence sequence ? sequence.items() : List.of(value);
        items.forEach(item -> values.add(item.asText("a value of the label " + label)));
        if (values.isEmpty()) {
          throw new ConfigException(value.location(), "the label " + label + " has no value to match.");
        }
        valuesByLabel.put(label, values);
      });
      if (valuesByLabel.isEmpty()) {
        throw new ConfigException(location, "a selector names no label.");
      }
      return new Selector(valuesByLabel, location);
    }
  }
}
