package dev.cloudeko.orchestrator.graph;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.common.graph.GraphTransformer;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.state.State;
import io.vertx.core.Future;
import java.util.List;
import java.util.Set;

public abstract class BaseGraphBuilder<SELF extends BaseGraphBuilder<SELF, G>, G> {

  private final SELF self;
  private final KeyEvaluator keys;
  private Project project;
  private State state;
  private Set<ResourceAddress> only = Set.of();

  @SuppressWarnings("unchecked")
  BaseGraphBuilder(KeyEvaluator keys) {
    this.self = (SELF) this;
    this.keys = keys;
  }

  public SELF project(Project project) {
    this.project = project;
    return self;
  }

  public SELF state(State state) {
    this.state = state;
    return self;
  }

  public SELF only(Set<ResourceAddress> only) {
    this.only = Set.copyOf(only);
    return self;
  }

  public Future<G> build() {
    if (project == null || state == null) {
      return Future.failedFuture(new IllegalStateException("A graph needs a project and a state, and has no "
          + (project == null ? "project" : "state") + "."));
    }
    Graph<GraphNode, Location> graph = new Graph<>();
    try {
      transformers().forEach(transformer -> transformer.transform(graph));
    } catch (ProjectException | IllegalArgumentException e) {
      return Future.failedFuture(e);
    }
    return Future.succeededFuture(newGraph(graph));
  }

  abstract List<GraphTransformer<GraphNode, Location>> transformers();

  abstract G newGraph(Graph<GraphNode, Location> graph);

  Project getProject() {
    return project;
  }

  State getState() {
    return state;
  }

  Set<ResourceAddress> getOnly() {
    return only;
  }

  KeyEvaluator getKeys() {
    return keys;
  }

  ReferenceTransformer references() {
    return new ReferenceTransformer(project, keys);
  }
}
