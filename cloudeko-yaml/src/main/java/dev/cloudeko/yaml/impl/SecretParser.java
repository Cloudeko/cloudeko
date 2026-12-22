package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.resource.Secret;

final class SecretParser implements SectionParser {

  @Override
  public Resource newResource(String name) {
    return new Secret(name);
  }

  @Override
  public void parseKeys(Resource resource, Node.Mapping keys, ValueParser values) {
    Secret secret = (Secret) resource;
    keys.entries().forEach((key, node) -> {
      if (!key.equals("description")) {
        throw new ProjectException(node.location(), secret.getAddress() + " has an unknown key " + key + ".");
      }
      secret.setDescription(values.text(node, secret.getAddress() + ".description"));
    });
  }
}
