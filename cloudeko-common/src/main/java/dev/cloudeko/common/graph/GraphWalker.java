package dev.cloudeko.common.graph;

import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A walk over a graph. It visits each node once every node it depends on succeeds, and visits nodes that do not depend
 * on each other at the same time. After the first failure, it visits no other node, waits for the visits that run, and
 * fails with that first failure.
 */
public final class GraphWalker<N, E> {

  private final Graph<N, E> graph;
  private Throwable failure;

  public GraphWalker(Graph<N, E> graph) {
    this.graph = graph;
  }

  /**
   * Walks the graph.
   *
   * @param visit the visit of one node
   * @return a future that completes when the walk ends, or fails with an {@link IllegalStateException} before any
   * visit when the graph has a cycle
   */
  public Future<Void> walk(Function<N, Future<Void>> visit) {
    if (!graph.findCycle().isEmpty()) {
      return Future.failedFuture(new IllegalStateException("The graph has a cycle: " + graph.findCycle() + "."));
    }
    Map<N, Future<Void>> walked = new HashMap<>();
    for (N node : graph.getOrder()) {
      List<Future<Void>> dependencies = graph.getDependencies(node).stream().map(walked::get).toList();
      walked.put(node, Future.all(dependencies).compose(_ -> start(node, visit)).transform(this::record));
    }
    return Future.join(new ArrayList<>(walked.values())).transform(_ -> finish());
  }

  private Future<Void> start(N node, Function<N, Future<Void>> visit) {
    return failure == null ? visit.apply(node) : Future.failedFuture(failure);
  }

  private Future<Void> record(AsyncResult<Void> result) {
    if (result.failed() && failure == null) {
      failure = result.cause();
    }
    return result.succeeded() ? Future.succeededFuture() : Future.failedFuture(result.cause());
  }

  private Future<Void> finish() {
    return failure == null ? Future.succeededFuture() : Future.failedFuture(failure);
  }
}
