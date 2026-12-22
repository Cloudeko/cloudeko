package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.PackageDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.UpdateDefinition;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class UpdateParser {

  private static final String UPDATES = "updates";

  private final Project project;
  private final HeaderParser header;

  UpdateParser(Project project, HeaderParser header) {
    this.project = project;
    this.header = header;
  }

  UpdateDefinition parse(Node node) {
    Node.Mapping updates = node.asMapping(UPDATES);
    updates.checkKeys(Set.of("feed", "key", "packages"), UPDATES);
    String key = updates.require("key", UPDATES).asText("updates.key");
    if (!key.startsWith("ed25519:")) {
      throw new ProjectException(updates.entries().get("key").location(), "updates.key is " + key + ", and must be "
          + "ed25519: and the public key in base64.");
    }
    Map<String, PackageDefinition> packages = new LinkedHashMap<>();
    Node.Mapping listed = updates.require("packages", UPDATES).asMapping("updates.packages");
    if (listed.entries().isEmpty()) {
      throw new ProjectException(listed.location(), "updates.packages lists no package.");
    }
    listed.entries().forEach((name, value) -> packages.put(name, parsePackage(name, value)));
    return new UpdateDefinition(updates.require("feed", UPDATES).asText("updates.feed"), key, packages, node
        .location());
  }

  private PackageDefinition parsePackage(String name, Node node) {
    header.checkName(name, node.location());
    String path = "updates.packages." + name;
    Node.Mapping keys = node.asMapping(path);
    keys.checkKeys(Set.of("artifact", "version"), path);
    Node artifact = keys.require("artifact", path);
    String address = artifact.asText(path + ".artifact");
    if (!address.startsWith("artifacts.") || !project.getResources().containsKey(toAddress(address))) {
      throw new ProjectException(artifact.location(), path + ".artifact names " + address + ", which is not an "
          + "artifact of the project.");
    }
    Node version = keys.require("version", path);
    String variable = version.asText(path + ".version");
    if (!variable.startsWith("var.") || !project.getVariables().containsKey(variable.substring(4))) {
      throw new ProjectException(version.location(), path + ".version names " + variable + ", which is not a "
          + "variable of the project.");
    }
    return new PackageDefinition(name, toAddress(address), variable.substring(4), node.location());
  }

  private ResourceAddress toAddress(String address) {
    int dot = address.indexOf('.');
    return new ResourceAddress(address.substring(0, dot), address.substring(dot + 1));
  }
}
