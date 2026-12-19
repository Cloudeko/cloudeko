package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A graph of the resources of a target, each with the resources it depends on and where its keys name them, in the
 * order of the file. A cycle fails its creation with a {@link ConfigException} at the first reference of the cycle,
 * which names each resource of the cycle and its line.
 */
public final class ResourceGraphImpl implements ResourceGraph {

  private final Map<String, Map<String, Location>> dependenciesByAddress;
  private final Map<String, Set<String>> dependentsByAddress = new LinkedHashMap<>();
  private final List<String> order = new ArrayList<>();

  public ResourceGraphImpl(Map<String, Map<String, Location>> dependenciesByAddress) {
    this.dependenciesByAddress = dependenciesByAddress;
    dependenciesByAddress.keySet().forEach(address -> dependentsByAddress.put(address, new LinkedHashSet<>()));
    dependenciesByAddress.forEach((address, dependencies) -> dependencies.keySet()
        .forEach(dependency -> dependentsByAddress.get(dependency).add(address)));
    Set<String> visited = new HashSet<>();
    for (String address : dependenciesByAddress.keySet()) {
      visit(address, new LinkedHashSet<>(), visited);
    }
  }

  @Override
  public List<String> getOrder() {
    return order;
  }

  @Override
  public Set<String> getDependencies(String address) {
    return dependenciesByAddress.get(address).keySet();
  }

  @Override
  public Set<String> getDependents(String address) {
    return dependentsByAddress.get(address);
  }

  @Override
  public Set<String> reach(Set<String> addresses) {
    Set<String> reached = new LinkedHashSet<>();
    for (String address : order) {
      if (addresses.contains(address) || getDependencies(address).stream().anyMatch(reached::contains)) {
        reached.add(address);
      }
    }
    return reached;
  }

  private void visit(String address, LinkedHashSet<String> path, Set<String> visited) {
    if (visited.contains(address)) {
      return;
    }
    if (path.contains(address)) {
      List<String> cycle = new ArrayList<>(path.reversed().stream().takeWhile(step -> !step.equals(address))
          .toList().reversed());
      cycle.addFirst(address);
      cycle.add(address);
      Location first = dependenciesByAddress.get(cycle.get(0)).get(cycle.get(1));
      throw new ConfigException(first, "a cycle: " + IntStream.range(0, cycle.size() - 1).mapToObj(
          index -> cycle.get(index) + " refers to " + cycle.get(index + 1) + " at line " + dependenciesByAddress.get(
              cycle.get(index)).get(cycle.get(index + 1)).line())
          .collect(Collectors.joining(", ")) + ".");
    }
    path.add(address);
    dependenciesByAddress.get(address).keySet().forEach(dependency -> visit(dependency, path, visited));
    path.remove(address);
    visited.add(address);
    order.add(address);
  }
}
