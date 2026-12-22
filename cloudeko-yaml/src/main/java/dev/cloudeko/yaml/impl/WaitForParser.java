package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import java.util.List;

final class WaitForParser {

  private final Project project;

  WaitForParser(Project project) {
    this.project = project;
  }

  List<Resource> parse(Node node, String name, Resource waiting) {
    return node.asSequence(name).items().stream().map(item -> find(item, name, waiting)).toList();
  }

  private Resource find(Node item, String name, Resource waiting) {
    String entry = item.asText("an entry of " + name);
    if (entry.equals(waiting.getAddress().toString())) {
      throw new ProjectException(item.location(), name + " names " + entry + ", which is the workload itself.");
    }
    String[] parts = entry.split("\\.", -1);
    boolean isWorkload = parts.length == 2 && parts[0].equals("workloads") && !parts[1].isEmpty();
    if (isWorkload && project.getResources().get(new ResourceAddress(entry)) instanceof Resource workload) {
      return workload;
    }
    throw new ProjectException(item.location(), name + " names " + entry + ", which is not a workload of the "
        + "project.");
  }
}
