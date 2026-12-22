package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.graph.DestroyEdgeTransformer;
import dev.cloudeko.orchestrator.graph.DestroyableResource;
import dev.cloudeko.orchestrator.graph.GraphNode;
import dev.cloudeko.orchestrator.graph.OrphanResource;
import dev.cloudeko.orchestrator.graph.OrphanTransformer;
import dev.cloudeko.orchestrator.graph.PlannableResource;
import dev.cloudeko.orchestrator.graph.ProjectTransformer;
import dev.cloudeko.orchestrator.graph.ReductionTransformer;
import dev.cloudeko.orchestrator.graph.ReferenceTransformer;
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

class EdgeTransformerTest {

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

  EdgeTransformerTest() {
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

  private List<String> dependencies(String address) {
    GraphNode node = graph.getNodes()
        .stream()
        .filter(candidate -> candidate.getAddress().toString().equals(address))
        .findFirst()
        .orElseThrow();
    return graph.getDependencies(node).stream().map(dependency -> dependency.getAddress().toString()).toList();
  }

  private void references() {
    new ReferenceTransformer(project, keys).transform(graph);
  }

  @Test
  void deletesAResourceAfterWhatDependsOnItAndAfterTheOrphans() {
    new ProjectTransformer(project, keys, resource -> new DestroyableResource(resource, null)).transform(graph);
    new OrphanTransformer(project, keys, state("builds.first", "builds.second"), address -> new OrphanResource(
        address, null)).transform(graph);
    references();

    new DestroyEdgeTransformer().transform(graph);

    assertThat(nodes()).containsExactly("builds.second", "builds.first", "workloads.proxy", "workloads.web",
        "artifacts.java");
    assertThat(dependencies("artifacts.java")).contains("workloads.web");
    assertThat(dependencies("workloads.web")).contains("workloads.proxy").doesNotContain("artifacts.java");
    assertThat(dependencies("workloads.proxy")).containsExactlyInAnyOrder("builds.first", "builds.second");
    assertThat(dependencies("builds.first")).containsExactly("builds.second");
    assertThat(dependencies("builds.second")).isEmpty();
  }

  @Test
  void putsEveryOtherNodeAfterEveryDeletion() {
    graph.add(new PlannableResource(web, false));
    graph.add(new OrphanResource(new ResourceAddress("builds.old"), null));
    graph.add(new DestroyableResource(java, null));

    new DestroyEdgeTransformer().transform(graph);

    assertThat(dependencies("workloads.web")).containsExactlyInAnyOrder("builds.old", "artifacts.java");
    assertThat(dependencies("artifacts.java")).containsExactly("builds.old");
  }

  @Test
  void removesAnEdgeToANodeThatTheOtherDependenciesReach() {
    GraphNode first = new TestNode("artifacts.first");
    GraphNode middle = new TestNode("artifacts.middle");
    GraphNode last = new TestNode("artifacts.last");
    graph.add(first);
    graph.add(middle);
    graph.add(last);
    graph.connect(middle, first, null);
    graph.connect(last, middle, null);
    graph.connect(last, first, null);

    new ReductionTransformer().transform(graph);

    assertThat(dependencies("artifacts.last")).containsExactly("artifacts.middle");
    assertThat(dependencies("artifacts.middle")).containsExactly("artifacts.first");
    assertThat(nodes()).containsExactly("artifacts.first", "artifacts.middle", "artifacts.last");
  }

  @Test
  void keepsTheEdgesOfADiamond() {
    GraphNode top = new TestNode("artifacts.top");
    GraphNode left = new TestNode("artifacts.left");
    GraphNode right = new TestNode("artifacts.right");
    GraphNode bottom = new TestNode("artifacts.bottom");
    List.of(top, left, right, bottom).forEach(graph::add);
    graph.connect(left, top, null);
    graph.connect(right, top, null);
    graph.connect(bottom, left, null);
    graph.connect(bottom, right, null);

    new ReductionTransformer().transform(graph);

    assertThat(dependencies("artifacts.bottom")).containsExactly("artifacts.left", "artifacts.right");
    assertThat(dependencies("artifacts.left")).containsExactly("artifacts.top");
  }
}
