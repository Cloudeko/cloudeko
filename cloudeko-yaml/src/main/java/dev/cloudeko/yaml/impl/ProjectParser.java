package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.value.Value;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class ProjectParser {

  private static final String FILE = "cloudeko.yaml";
  private static final String NAME = "name";
  private static final String VERSION = "version";
  private static final String ENVIRONMENTS = "environments";
  private static final String VARIABLES = "variables";
  private static final String UPDATES = "updates";
  private static final Set<String> TOP_KEYS = Set.of(NAME, VERSION, "labels", "targets", ENVIRONMENTS, VARIABLES,
      UPDATES);

  private final Node.Mapping root;
  private final Project project = new Project();
  private final Map<String, SectionParser> sections = new LinkedHashMap<>();
  private final HeaderParser header = new HeaderParser(project);
  private final Map<String, EnvironmentDefinition> definitions = new LinkedHashMap<>();
  private final Map<Resource, Node.Mapping> resourceKeys = new LinkedHashMap<>();

  ProjectParser(Node document) {
    this.root = document.asMapping(FILE);
    sections.put("artifacts", new ArtifactParser());
    sections.put("builds", new BuildParser());
    sections.put("secrets", new SecretParser());
    sections.put("workloads", new WorkloadParser(new WaitForParser(project)));
  }

  Map<String, String> parseEnvironments() {
    Node node = root.require(ENVIRONMENTS, FILE);
    Map<String, String> files = new LinkedHashMap<>();
    node.asMapping(ENVIRONMENTS).entries().forEach((name, value) -> {
      header.checkName(name, value.location());
      String path = "environments." + name;
      Node.Mapping environment = value.asMapping(path);
      environment.checkKeys(Set.of("mode", "values"), path);
      String mode = environment.require("mode", path).asText(path + ".mode");
      EnvironmentMode environmentMode = switch (mode) {
        case "live" -> EnvironmentMode.LIVE;
        case "immutable" -> EnvironmentMode.IMMUTABLE;
        default -> throw new ProjectException(environment.entries().get("mode").location(), path + ".mode is " + mode
            + ", and must be live or immutable.");
      };
      files.put(name, environment.require("values", path).asText(path + ".values"));
      definitions.put(name, new EnvironmentDefinition(name, environmentMode, Map.of(), value.location()));
    });
    if (files.isEmpty()) {
      throw new ProjectException(node.location(), "environments declares no environment.");
    }
    return files;
  }

  Project parse(Map<String, String> files, Map<String, Node> values) {
    project.setName(root.require(NAME, FILE).asText(NAME));
    project.setVersion(root.require(VERSION, FILE).asText(VERSION));
    header.parseLabels(root.require("labels", FILE));
    SelectorValidator labels = new SelectorValidator(project.getLabels(), definitions.keySet());
    header.parseTargets(root.require("targets", FILE), labels);
    root.entries().forEach((key, value) -> addEntries(key, value, labels));
    Node declared = root.entries().get(VARIABLES);
    Set<String> variableNames = declared == null ? Set.of() : declared.asMapping(VARIABLES).entries().keySet();
    TextParser texts = new TextParser(project, variableNames);
    resourceKeys.forEach((resource, keys) -> sections.get(resource.getSection()).parseKeys(resource, keys,
        new ValueParser(texts, resource)));
    ValueParser variables = new ValueParser(texts, null);
    if (declared != null) {
      header.parseVariables(declared, variables, labels);
    }
    Node updates = root.entries().get(UPDATES);
    if (updates != null) {
      project.setUpdates(new UpdateParser(project, header).parse(updates));
    }
    project.addFile(FILE);
    definitions.values().forEach(environment -> {
      String file = files.get(environment.name());
      Map<String, Value<?>> environmentValues = new LinkedHashMap<>();
      values.get(environment.name()).asMapping(file).entries().forEach((name, value) -> environmentValues.put(name,
          readValue(name, value, variableNames, variables, labels)));
      project.addEnvironment(new EnvironmentDefinition(environment.name(), environment.mode(), environmentValues,
          environment.location()));
      project.addFile(file);
    });
    return project;
  }

  private void addEntries(String key, Node value, SelectorValidator labels) {
    if (sections.containsKey(key)) {
      value.asMapping(key).entries().forEach((name, keys) -> addResource(key, name, keys, labels));
    } else if (!TOP_KEYS.contains(key)) {
      throw new ProjectException(value.location(), FILE + " has an unknown key " + key + ".");
    }
  }

  private Value<String> readValue(String name, Node value, Set<String> variableNames, ValueParser variables,
      SelectorValidator labels) {
    value.checkLabels(labels, "var." + name);
    if (!variableNames.contains(name)) {
      throw new ProjectException(value.location(), "the variable " + name + " is not declared in variables.");
    }
    return variables.writtenText(value, "var." + name);
  }

  private void addResource(String section, String name, Node node, SelectorValidator labels) {
    header.checkName(name, node.location());
    Resource resource = sections.get(section).newResource(name).setLocation(node.location());
    Map<String, Node> keys = new LinkedHashMap<>(node.asMapping(resource.getAddress().toString()).entries());
    Node when = keys.remove("when");
    if (when != null) {
      String whenName = resource.getAddress() + ".when";
      resource.setWhen(labels.check(when.asMapping(whenName), whenName));
    }
    keys.forEach((key, value) -> value.checkLabels(labels, resource.getAddress() + "." + key));
    resourceKeys.put(resource, new Node.Mapping(keys, node.location()));
    project.add(resource);
  }
}
