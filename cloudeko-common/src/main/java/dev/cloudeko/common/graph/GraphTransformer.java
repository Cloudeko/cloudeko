package dev.cloudeko.common.graph;

/**
 * A change to a graph that adds, removes, or connects nodes.
 */
@FunctionalInterface
public interface GraphTransformer<N, E> {

  void transform(Graph<N, E> graph);
}
