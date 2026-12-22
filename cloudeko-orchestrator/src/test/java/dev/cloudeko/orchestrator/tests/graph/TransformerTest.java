package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.graph.GraphNode;
import dev.cloudeko.orchestrator.graph.NeededTransformer;
import dev.cloudeko.orchestrator.graph.OnlyTransformer;
import dev.cloudeko.orchestrator.graph.OrphanResource;
import dev.cloudeko.orchestrator.graph.OrphanTransformer;
import dev.cloudeko.orchestrator.graph.PlannableResource;
import dev.cloudeko.orchestrator.graph.ProjectTransformer;
import dev.cloudeko.orchestrator.graph.ReferenceTransformer;
import dev.cloudeko.orchestrator.graph.StateTransformer;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.tests.evaluation.ProjectEvaluator;
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class TransformerTest {

  private final Target target = new Target().addLabel("os", "linux").addLabel("env", "dev");
  private final Artifact java = new Artifact("java").setPath("java");
  private final Artifact windows = new Artifact("windows");
  private final Workload web = new Workload("web").setRun("always").setDir(java.getDir());
  private final Workload proxy = new Workload("proxy").setRun("always").setDir(web.getData());
  private final Project project = new Project().addTarget(Map.of("os", "linux")).add(java).add(windows).add(web).add(
      proxy);
  private final ProjectEvaluator compiler = new ProjectEvaluator(project);
  private final KeyEvaluator keys = compiler.keys(target, (SecretKey) null);
  private final Graph<GraphNode, Location> graph = new Graph<>();

  TransformerTest() {
    windows.setWhen(new Selector(Map.of("os", Set.of("windows"))));
  }

  private State state(String... addresses) {
    Map<ResourceAddress, ResourceState> resources = new LinkedHashMap<>();
    for (String address : addresses) {
      resources.put(new ResourceAddress(address), new ResourceState(address.substring(0, address.indexOf('.')),
          Map.of(), new JsonObject(), new JsonObject()));
    }
    return new State(3, resources, Map.of());
  }

  private List<String> nodes() {
    return graph.getOrder().stream().map(node -> node.getAddress().toString()).toList();
  }

  private void plannable() {
    new ProjectTransformer(project, keys, resource -> new PlannableResource(resource, false)).transform(graph);
  }

  private void references() {
    new ReferenceTransformer(project, keys).transform(graph);
  }

  @Test
  void addsANodeForEachResourceOfTheTargetInTheOrderOfTheModel() {
    plannable();

    assertThat(nodes()).containsExactly("artifacts.java", "workloads.web", "workloads.proxy");
    assertThat(graph.getNodes()).allMatch(PlannableResource.class::isInstance);
  }

  @Test
  void leavesOutAResourceThatTheOperationHasNoNodeFor() {
    new ProjectTransformer(project, keys, resource -> resource == web ? null
        : new PlannableResource(resource,
            false))
        .transform(graph);

    assertThat(nodes()).containsExactly("artifacts.java", "workloads.proxy");
  }

  @Test
  void addsTheOrphansBeforeTheOtherNodesTheLastAppliedFirst() {
    plannable();

    new OrphanTransformer(project, keys, state("artifacts.java", "builds.old", "artifacts.windows",
        "workloads.gone"), address -> new OrphanResource(address, null)).transform(graph);

    assertThat(nodes()).containsExactly("workloads.gone", "artifacts.windows", "builds.old", "artifacts.java",
        "workloads.web", "workloads.proxy");
    assertThat(graph.getNodes().subList(0, 3)).allMatch(OrphanResource.class::isInstance);
  }

  @Test
  void addsNoOrphanWhenTheModelHasEveryResourceOfTheState() {
    plannable();

    new OrphanTransformer(project, keys, state("artifacts.java", "workloads.web"), address -> new OrphanResource(
        address, null)).transform(graph);

    assertThat(nodes()).containsExactly("artifacts.java", "workloads.web", "workloads.proxy");
  }

  @Test
  void leavesOutAnOrphanThatTheOperationHasNoNodeFor() {
    new OrphanTransformer(project, keys, state("builds.old", "builds.kept"), address -> address.getName().equals(
        "kept") ? new OrphanResource(address, null) : null).transform(graph);

    assertThat(nodes()).containsExactly("builds.kept");
  }

  @Test
  void keepsTheNodesOfTheResourcesInTheState() {
    plannable();

    new StateTransformer(state("workloads.web", "builds.old")).transform(graph);

    assertThat(nodes()).containsExactly("workloads.web");
  }

  @Test
  void keepsEveryNodeWhenTheOperationIsNotLimited() {
    plannable();

    new OnlyTransformer(Set.of(), Set.of(), state(), target).transform(graph);

    assertThat(nodes()).containsExactly("artifacts.java", "workloads.web", "workloads.proxy");
  }

  @Test
  void keepsTheNodesItIsLimitedToAndWhatDependsOnThem() {
    plannable();
    references();

    new OnlyTransformer(Set.of(new ResourceAddress("workloads.web")), Set.of(), state(), target).transform(graph);

    assertThat(nodes()).containsExactly("workloads.web", "workloads.proxy");
  }

  @Test
  void keepsNoNodeWhenTheOperationNeedsNoNode() {
    plannable();
    references();

    new NeededTransformer(Set.of()).transform(graph);

    assertThat(nodes()).isEmpty();
  }

  @Test
  void keepsTheNodesTheOperationNeedsAndWhatTheyDependOn() {
    plannable();
    references();

    new NeededTransformer(Set.of(new ResourceAddress("workloads.web"))).transform(graph);

    assertThat(nodes()).containsExactly("artifacts.java", "workloads.web");
  }

  @Test
  void keepsOnlyANeededNodeThatDependsOnNothing() {
    plannable();
    references();

    new NeededTransformer(Set.of(new ResourceAddress("artifacts.java"))).transform(graph);

    assertThat(nodes()).containsExactly("artifacts.java");
  }

  @Test
  void acceptsANameThatOnlyTheStateHas() {
    plannable();

    new OnlyTransformer(Set.of(new ResourceAddress("builds.old")), Set.of(new ResourceAddress("builds.old")), state(
        "builds.old"), target).transform(graph);

    assertThat(nodes()).isEmpty();
  }

  @Test
  void failsOnANameThatIsNeitherANodeNorInTheState() {
    plannable();

    assertThat(catchThrowable(() -> new OnlyTransformer(Set.of(), Set.of(new ResourceAddress("workloads.wether")),
        state(), target).transform(graph))).isInstanceOf(IllegalArgumentException.class).hasMessage(
            "workloads.wether is neither a resource of the target {os=linux, env=dev} nor in the state.");
  }
}
