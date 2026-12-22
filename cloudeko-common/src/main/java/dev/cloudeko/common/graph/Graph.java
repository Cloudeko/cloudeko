package dev.cloudeko.common.graph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A directed graph in which each node depends on others, and each edge has a label, such as where the dependency was
 * written. It keeps its nodes in the order they were added. Its order puts each node after what it depends on, and
 * otherwise keeps the order they were added in. It is not thread safe.
 *
 * @param <N> the node type, compared with {@code equals}
 * @param <E> the label type
 */
public final class Graph<N, E> {

  private final Set<N> nodes = new LinkedHashSet<>();
  private final Map<N, Map<N, E>> dependencies = new LinkedHashMap<>();
  private final Map<N, Set<N>> dependents = new LinkedHashMap<>();

  /**
   * Adds a node after the others.
   *
   * @throws IllegalArgumentException when the graph has the node already
   */
  public void add(N node) {
    if (!nodes.add(node)) {
      throw new IllegalArgumentException("The graph has the node " + node + " already.");
    }
    dependencies.put(node, new LinkedHashMap<>());
    dependents.put(node, new LinkedHashSet<>());
  }

  /**
   * Adds a node before the others.
   *
   * @throws IllegalArgumentException when the graph has the node already
   */
  public void addFirst(N node) {
    List<N> order = new ArrayList<>(nodes);
    add(node);
    order.addFirst(node);
    reorder(order);
  }

  /**
   * Removes a node and its edges.
   */
  public void remove(N node) {
    dependencies.remove(node).keySet().forEach(dependency -> dependents.get(dependency).remove(node));
    dependents.remove(node).forEach(dependent -> dependencies.get(dependent).remove(node));
    nodes.remove(node);
  }

  /**
   * Returns the nodes.
   *
   * @return the nodes, in the order they were added
   */
  public List<N> getNodes() {
    return List.copyOf(nodes);
  }

  /**
   * Makes a node depend on another. An edge that exists keeps its first label.
   */
  public void connect(N node, N dependency, E label) {
    dependencies.get(node).putIfAbsent(dependency, label);
    dependents.get(dependency).add(node);
  }

  public void disconnect(N node, N dependency) {
    dependencies.get(node).remove(dependency);
    dependents.get(dependency).remove(node);
  }

  /**
   * Returns the label of the edge from a node to a node it depends on.
   *
   * @return the label, or {@code null} when there is no such edge
   */
  public E getLabel(N node, N dependency) {
    return dependencies.get(node).get(dependency);
  }

  /**
   * Returns the nodes that a node depends on.
   *
   * @return the nodes, in the order the edges were made
   */
  public Set<N> getDependencies(N node) {
    return Collections.unmodifiableSet(dependencies.get(node).keySet());
  }

  /**
   * Returns the nodes that depend on a node.
   *
   * @return the nodes, in the order the edges were made
   */
  public Set<N> getDependents(N node) {
    return Collections.unmodifiableSet(dependents.get(node));
  }

  /**
   * Puts the nodes in a new order, which {@link #getOrder()} keeps where the edges allow.
   *
   * @throws IllegalArgumentException when the order does not have each node exactly once
   */
  public void reorder(List<N> order) {
    if (order.size() != nodes.size() || !new HashSet<>(order).equals(nodes)) {
      throw new IllegalArgumentException("The order " + order + " does not have each node of the graph exactly once.");
    }
    nodes.clear();
    nodes.addAll(order);
  }

  /**
   * Finds the first cycle. The cycle starts at a node, follows its dependencies, and ends with the same node.
   *
   * @return the cycle, or an empty list when there is none
   */
  public List<N> findCycle() {
    return new GraphOrder<>(this).findCycle();
  }

  /**
   * Returns every node, each after the nodes it depends on.
   *
   * @return the nodes in order
   * @throws IllegalStateException when the graph has a cycle
   */
  public List<N> getOrder() {
    return new GraphOrder<>(this).getOrder();
  }
}
