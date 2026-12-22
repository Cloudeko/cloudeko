package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.resource.Build;

final class BuildParser implements SectionParser {

  @Override
  public Resource newResource(String name) {
    return new Build(name);
  }

  @Override
  public void parseKeys(Resource resource, Node.Mapping keys, ValueParser values) {
    Build build = (Build) resource;
    keys.entries().forEach((key, node) -> {
      String name = build.getAddress() + "." + key;
      switch (key) {
        case "dir" -> build.setDir(values.text(node, name));
        case "command" -> build.setCommand(values.textList(node, name));
        case "path" -> build.setPath(values.textList(node, name));
        case "env" -> node.asMapping(name).entries().forEach((variable, value) -> build.setEnv(variable, values.text(
            value, name + "." + variable)));
        case "inputs" -> build.setInputs(values.textList(node, name));
        case "outputs" -> build.setOutputs(values.textList(node, name));
        default -> throw new ProjectException(node.location(), build.getAddress() + " has an unknown key " + key
            + ".");
      }
    });
  }
}
