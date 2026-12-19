package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.EnvironmentMode;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.EnvironmentDefinition;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.config.internal.VariableDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class ConfigParser {

  private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");
  private static final Set<String> ENGINE_KEYS = Set.of("name", "version", "labels", "targets", "environments",
      "variables");

  Config parse(Node document) {
    String fileName = "cloudeko.yaml";
    Node.Mapping root = document.asMapping(fileName);
    String name = root.require("name", fileName).asText("name");
    String version = root.require("version", fileName).asText("version");
    Map<String, EnvironmentDefinition> environments = parseEnvironments(root.require("environments", fileName));
    Map<String, Set<String>> labels = parseLabels(root.require("labels", fileName));
    labels.put("env", environments.keySet());
    List<Target> targets = parseTargets(root.require("targets", fileName), labels);
    Map<String, VariableDefinition> variables = new LinkedHashMap<>();
    if (root.entries().containsKey("variables")) {
      root.entries().get("variables").asMapping("variables").entries().forEach((variable, value) -> variables.put(
          variable, parseVariable(variable, value)));
    }
    Map<String, Resource> resources = new LinkedHashMap<>();
    root.entries().forEach((section, value) -> {
      if (!ENGINE_KEYS.contains(section)) {
        checkName(section, value.location());
        value.asMapping(section).entries().forEach((resourceName, keys) -> {
          Resource resource = parseResource(section, resourceName, keys);
          resource.keys().checkLabels(labels);
          if (resource.compatibleWith() != null) {
            resource.compatibleWith().checkLabels(labels);
          }
          resources.put(resource.address(), resource);
        });
      }
    });
    for (VariableDefinition variable : variables.values()) {
      if (variable.defaultValue() != null) {
        variable.defaultValue().checkLabels(labels);
      }
    }
    return new Config(name, version, labels, targets, environments, variables, resources);
  }

  private Map<String, EnvironmentDefinition> parseEnvironments(Node node) {
    Map<String, EnvironmentDefinition> environments = new LinkedHashMap<>();
    node.asMapping("environments").entries().forEach((name, value) -> {
      checkName(name, value.location());
      String path = "environments." + name;
      Node.Mapping environment = value.asMapping(path);
      environment.checkKeys(Set.of("mode", "values"), path);
      String mode = environment.require("mode", path).asText(path + ".mode");
      environments.put(name, new EnvironmentDefinition(name, switch (mode) {
        case "live" -> EnvironmentMode.LIVE;
        case "immutable" -> EnvironmentMode.IMMUTABLE;
        default -> throw new ConfigException(environment.entries().get("mode").location(), path + ".mode is " + mode
            + ", and must be live or immutable.");
      }, environment.require("values", path).asText(path + ".values"), value.location()));
    });
    if (environments.isEmpty()) {
      throw new ConfigException(node.location(), "environments declares no environment.");
    }
    return environments;
  }

  private Map<String, Set<String>> parseLabels(Node node) {
    Map<String, Set<String>> labels = new LinkedHashMap<>();
    node.asMapping("labels").entries().forEach((label, value) -> {
      checkName(label, value.location());
      if (label.equals("env")) {
        throw new ConfigException(value.location(), "labels cannot declare env, whose values are the environments.");
      }
      Set<String> values = new LinkedHashSet<>();
      for (Node item : value.asSequence("labels." + label).items()) {
        String text = item.asText("a value of labels." + label);
        if (!values.add(text)) {
          throw new ConfigException(item.location(), "labels." + label + " has " + text + " twice.");
        }
      }
      if (values.isEmpty()) {
        throw new ConfigException(value.location(), "labels." + label + " has no values.");
      }
      labels.put(label, values);
    });
    return labels;
  }

  private List<Target> parseTargets(Node node, Map<String, Set<String>> labels) {
    List<Target> targets = new ArrayList<>();
    for (Node item : node.asSequence("targets").items()) {
      Node.Mapping mapping = item.asMapping("a target");
      if (mapping.entries().containsKey("env")) {
        throw new ConfigException(item.location(), "a target cannot set env, which each environment sets.");
      }
      mapping.toSelector().checkLabels(labels);
      Target target = new Target();
      mapping.entries().forEach((label, value) -> target.addLabel(label, value.asText("the label " + label
          + " of a target")));
      for (String label : labels.keySet()) {
        if (!label.equals("env") && !target.getLabels().containsKey(label)) {
          throw new ConfigException(item.location(), "the target " + target + " has no value for the label " + label
              + ".");
        }
      }
      if (targets.contains(target)) {
        throw new ConfigException(item.location(), "the target " + target + " is listed twice.");
      }
      targets.add(target);
    }
    if (targets.isEmpty()) {
      throw new ConfigException(node.location(), "targets lists no target.");
    }
    return targets;
  }

  private VariableDefinition parseVariable(String name, Node node) {
    checkName(name, node.location());
    String path = "variables." + name;
    Node.Mapping variable = node.asMapping(path);
    variable.checkKeys(Set.of("type", "default", "description"), path);
    String type = variable.require("type", path).asText(path + ".type");
    if (!type.equals("string")) {
      throw new ConfigException(variable.entries().get("type").location(), path + ".type is " + type
          + ", and must be string.");
    }
    Node description = variable.entries().get("description");
    return new VariableDefinition(name, type, variable.entries().get("default"), description == null ? null
        : description
            .asText(path + ".description"),
        node.location());
  }

  private Resource parseResource(String section, String name, Node node) {
    checkName(name, node.location());
    String address = section + "." + name;
    Map<String, Node> keys = new LinkedHashMap<>(node.asMapping(address).entries());
    Node compatibleWith = keys.remove("compatible_with");
    return new Resource(section, name, new Node.Mapping(keys, node.location()), compatibleWith == null ? null
        : compatibleWith.asMapping(address + ".compatible_with").toSelector(), node.location());
  }

  private void checkName(String name, Location location) {
    if (!NAME.matcher(name).matches()) {
      throw new ConfigException(location, name + " is not a name: a name starts with a letter, and holds only "
          + "letters, digits, - and _.");
    }
  }
}
