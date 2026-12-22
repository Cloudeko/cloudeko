package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.Value;

final class ArtifactParser implements SectionParser {

  @Override
  public Resource newResource(String name) {
    return new Artifact(name);
  }

  @Override
  public void parseKeys(Resource resource, Node.Mapping keys, ValueParser values) {
    Artifact artifact = (Artifact) resource;
    keys.entries().forEach((key, node) -> {
      String name = artifact.getAddress() + "." + key;
      switch (key) {
        case "path" -> artifact.setPath(values.text(node, name));
        case "url" -> artifact.setUrl(values.text(node, name));
        case "strip" -> artifact.setStrip(checkStrip(values.integer(node, name), name));
        default -> throw new ProjectException(node.location(), artifact.getAddress() + " has an unknown key " + key
            + ".");
      }
    });
    Node path = keys.entries().get("path");
    Node url = keys.entries().get("url");
    if (path != null && url != null) {
      throw new ProjectException(url.location(), artifact.getAddress() + " has both path and url, and must have "
          + "exactly one of them.");
    }
    if (path == null && url == null) {
      throw new ProjectException(keys.location(), artifact.getAddress() + " has neither path nor url, and must have "
          + "exactly one of them.");
    }
  }

  private Value<Integer> checkStrip(Value<Integer> strip, String name) {
    switch (strip) {
      case Literal<Integer> literal when literal.getValue() < 0 -> throw new ProjectException(literal.getLocation(),
          name + " is " + literal.getValue() + ", and must be 0 or more.");
      case Select<Integer> select -> {
        select.getEntries().forEach(entry -> checkStrip(entry.value(), name));
        if (select.getDefault() != null) {
          checkStrip(select.getDefault(), name);
        }
      }
      default -> {
      }
    }
    return strip;
  }
}
