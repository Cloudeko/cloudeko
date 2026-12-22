package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.resource.Workload;
import java.util.LinkedHashMap;
import java.util.Map;

final class WorkloadParser implements SectionParser {

  private final WaitForParser waitFor;

  WorkloadParser(WaitForParser waitFor) {
    this.waitFor = waitFor;
  }

  @Override
  public Resource newResource(String name) {
    return new Workload(name);
  }

  @Override
  public void parseKeys(Resource resource, Node.Mapping keys, ValueParser values) {
    Workload workload = (Workload) resource;
    keys.entries().forEach((key, node) -> {
      String name = workload.getAddress() + "." + key;
      switch (key) {
        case "run" -> workload.setRun(values.text(node, name));
        case "command" -> workload.setCommand(values.textList(node, name));
        case "dir" -> workload.setDir(values.text(node, name));
        case "path" -> workload.setPath(values.textList(node, name));
        case "env" -> node.asMapping(name).entries().forEach((variable, value) -> workload.setEnv(variable, values
            .text(value, name + "." + variable)));
        case "ready" -> parseReady(workload, node.asMapping(name), name, values);
        case "stop" -> workload.setStop(values.text(node, name));
        case "wait_for" -> waitFor.parse(node, name, workload).forEach(workload::waitFor);
        default -> throw new ProjectException(node.location(), workload.getAddress() + " has an unknown key " + key
            + ".");
      }
    });
  }

  private void parseReady(Workload workload, Node.Mapping ready, String name, ValueParser values) {
    Map<String, Node> entries = new LinkedHashMap<>(ready.entries());
    Node timeout = entries.remove("timeout");
    if (entries.size() != 1) {
      throw new ProjectException(ready.location(), name + " must have exactly one of http, tcp, or socket.");
    }
    Map.Entry<String, Node> check = entries.entrySet().iterator().next();
    String path = name + "." + check.getKey();
    workload.setReady(switch (check.getKey()) {
      case "http" -> new HttpReadyCheck(values.text(check.getValue(), path));
      case "tcp" -> new TcpReadyCheck(values.text(check.getValue(), path));
      case "socket" -> new SocketReadyCheck(values.text(check.getValue(), path));
      default -> throw new ProjectException(check.getValue().location(), name + " has an unknown key " + check
          .getKey() + ": it must have exactly one of http, tcp, or socket, and may have timeout.");
    });
    if (timeout != null) {
      workload.setReadyTimeout(values.text(timeout, name + ".timeout"));
    }
  }
}
