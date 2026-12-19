package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.config.internal.Select;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What each resource of one target refers to, through its keys, the variables they read and {@code wait_for}.
 */
final class ResourceGraphBuilder {

  private final Config config;
  private final ExpressionCompiler compiler;
  private final Target target;
  private final VariableValues variables;

  ResourceGraphBuilder(Config config, ExpressionCompiler compiler, Target target, Map<String, Node> values) {
    this.config = config;
    this.compiler = compiler;
    this.target = target;
    this.variables = new VariableValues(config, compiler, target, values);
  }

  /**
   * Returns the graph of the resources of the target, from the references of their keys and {@code wait_for}.
   *
   * @throws ConfigException on a cycle, and on {@code wait_for} naming a resource that does not exist for the target
   */
  ResourceGraph build() {
    Map<String, Map<String, Location>> dependenciesByAddress = new LinkedHashMap<>();
    for (Resource resource : config.resourcesByAddress().values()) {
      if (resource.isCompatible(target)) {
        Node.Mapping keys = resource.keys().resolve(target, resource.address()).asMapping(resource.address());
        Map<String, Location> dependencies = new LinkedHashMap<>();
        findDependencies(keys, resource.section(), dependencies);
        Node waitFor = keys.entries().get("wait_for");
        for (Node item : waitFor == null ? List.<Node> of() : waitFor.asSequence("wait_for").items()) {
          String address = item.asText("an entry of wait_for");
          Resource waited = config.resourcesByAddress().get(address);
          if (waited == null || !waited.isCompatible(target)) {
            throw new ConfigException(item.location(), resource.address() + ".wait_for names " + address
                + ", which does not exist for the target " + target + ".");
          }
          dependencies.putIfAbsent(address, item.location());
        }
        dependenciesByAddress.put(resource.address(), dependencies);
      }
    }
    return new ResourceGraphImpl(dependenciesByAddress);
  }

  private void findDependencies(Node node, String section, Map<String, Location> dependencies) {
    switch (node) {
      case Node.Scalar scalar -> {
        for (Reference reference : compiler.compile(scalar.text(), scalar.location(), section).getReferences()) {
          switch (reference) {
            case Reference.ResourceReference resource -> dependencies.putIfAbsent(resource.address(), scalar
                .location());
            case Reference.VariableReference variable -> variables.findResources(variable.name(), new HashSet<>())
                .forEach(address -> dependencies.putIfAbsent(address, scalar.location()));
            case Reference.TargetReference _,Reference.SelfReference _ -> {
            }
          }
        }
      }
      case Node.Sequence sequence -> sequence.items().forEach(item -> findDependencies(item, section, dependencies));
      case Node.Mapping mapping -> mapping.entries().values().forEach(value -> findDependencies(value, section,
          dependencies));
      case Select select -> throw new IllegalStateException("A select at " + select.location()
          + " is left after its resolution.");
    }
  }

}
