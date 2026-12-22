package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.VariableDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class HeaderParser {

  private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");

  private final Project project;

  HeaderParser(Project project) {
    this.project = project;
  }

  void parseLabels(Node node) {
    node.asMapping("labels").entries().forEach((label, value) -> {
      checkName(label, value.location());
      if (label.equals("env")) {
        throw new ProjectException(value.location(), "labels cannot declare env, whose values are the environments.");
      }
      Set<String> labelValues = new LinkedHashSet<>();
      for (Node item : value.asSequence("labels." + label).items()) {
        String text = item.asText("a value of labels." + label);
        if (!labelValues.add(text)) {
          throw new ProjectException(item.location(), "labels." + label + " has " + text + " twice.");
        }
      }
      if (labelValues.isEmpty()) {
        throw new ProjectException(value.location(), "labels." + label + " has no values.");
      }
      project.addLabel(label, List.copyOf(labelValues));
    });
  }

  void parseTargets(Node node, SelectorValidator labels) {
    List<Map<String, String>> targets = new ArrayList<>();
    for (Node item : node.asSequence("targets").items()) {
      Map<String, String> target = parseTarget(item, labels);
      if (targets.contains(target)) {
        throw new ProjectException(item.location(), "the target " + target + " is listed twice.");
      }
      targets.add(target);
      project.addTarget(target);
    }
    if (targets.isEmpty()) {
      throw new ProjectException(node.location(), "targets lists no target.");
    }
  }

  private Map<String, String> parseTarget(Node item, SelectorValidator labels) {
    Node.Mapping mapping = item.asMapping("a target");
    if (mapping.entries().containsKey("env")) {
      throw new ProjectException(item.location(), "a target cannot set env, which each environment sets.");
    }
    labels.check(mapping, "targets");
    Map<String, String> target = new LinkedHashMap<>();
    mapping.entries().forEach((label, value) -> target.put(label, value.asText("the label " + label
        + " of a target")));
    project.getLabels()
        .keySet()
        .stream()
        .filter(label -> !target.containsKey(label))
        .findFirst()
        .ifPresent(label -> {
          throw new ProjectException(item.location(), "the target " + target + " has no value for the label "
              + label + ".");
        });
    return target;
  }

  void parseVariables(Node node, ValueParser values, SelectorValidator labels) {
    node.asMapping("variables").entries().forEach((name, value) -> {
      checkName(name, value.location());
      String path = "variables." + name;
      Node.Mapping variable = value.asMapping(path);
      variable.checkKeys(Set.of("type", "default", "description"), path);
      String type = variable.require("type", path).asText(path + ".type");
      if (!type.equals("string")) {
        throw new ProjectException(variable.entries().get("type").location(), path + ".type is " + type
            + ", and must be string.");
      }
      Node fallback = variable.entries().get("default");
      Node description = variable.entries().get("description");
      if (fallback != null) {
        fallback.checkLabels(labels, path + ".default");
      }
      project.addVariable(new VariableDefinition(name, fallback == null ? null
          : values.writtenText(fallback, "var."
              + name),
          description == null ? null : description.asText(path + ".description"), value.location()));
    });
  }

  void checkName(String name, Location location) {
    if (!NAME.matcher(name).matches()) {
      throw new ProjectException(location, name + " is not a name: a name starts with a letter, and holds only "
          + "letters, digits, - and _.");
    }
  }
}
