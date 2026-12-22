package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.graph.ApplyGraphBuilder;
import dev.cloudeko.orchestrator.graph.ApplyableResource;
import dev.cloudeko.orchestrator.graph.DestroyGraphBuilder;
import dev.cloudeko.orchestrator.graph.DestroyableResource;
import dev.cloudeko.orchestrator.graph.GraphNode;
import dev.cloudeko.orchestrator.graph.OrphanResource;
import dev.cloudeko.orchestrator.graph.PlanGraphBuilder;
import dev.cloudeko.orchestrator.graph.PlannableResource;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.tests.evaluation.ProjectEvaluator;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class GraphBuilderTest {

  private final Target target = new Target().addLabel("os", "linux").addLabel("env", "dev");
  private final Artifact java = new Artifact("java").setPath("java");
  private final Workload web = new Workload("web").setRun("always").setDir(java.getDir());
  private final Project project = new Project().addTarget(Map.of("os", "linux")).add(java).add(web);
  private final KeyEvaluator keys = new ProjectEvaluator(project).keys(target, (SecretKey) null);

  private State state(String... addresses) {
    Map<ResourceAddress, ResourceState> resources = new LinkedHashMap<>();
    for (String address : addresses) {
      resources.put(new ResourceAddress(address), new ResourceState(address.substring(0, address.indexOf('.')),
          Map.of(), new JsonObject(), new JsonObject()));
    }
    return new State(3, resources, Map.of());
  }

  private List<String> order(Graph<GraphNode, Location> graph) {
    return graph.getOrder().stream().map(node -> node.getAddress().toString()).toList();
  }

  private GraphNode node(Graph<GraphNode, Location> graph, String address) {
    return graph.getNodes()
        .stream()
        .filter(node -> node.getAddress().toString().equals(address))
        .findFirst()
        .orElseThrow();
  }

  private ResourceChange change(String address, ChangeAction action) {
    return new ResourceChange().setAction(action).setAddress(new ResourceAddress(address)).setReasons(List.of());
  }

  private Plan plan(long serial, ResourceChange... changes) {
    return new Plan().setSerial(serial).setEnvironment("dev").setTarget(target).setChanges(List.of(changes));
  }

  @Test
  void failsWithoutAProject() {
    assertThat(new PlanGraphBuilder(keys).state(state()).build().cause()).isInstanceOf(IllegalStateException.class)
        .hasMessage("A graph needs a project and a state, and has no project.");
  }

  @Test
  void failsWithoutAState() {
    assertThat(new DestroyGraphBuilder(keys).project(project).build().cause())
        .hasMessage("A graph needs a project and a state, and has no state.");
  }

  @Test
  void plansEachResourceAfterTheOrphans() {
    Graph<GraphNode, Location> graph = new PlanGraphBuilder(keys).project(project)
        .state(state("builds.old"))
        .build()
        .await()
        .getGraph();

    assertThat(order(graph)).containsExactly("builds.old", "artifacts.java", "workloads.web");
    assertThat(node(graph, "builds.old")).isInstanceOf(OrphanResource.class);
    assertThat(node(graph, "workloads.web")).isInstanceOf(PlannableResource.class);
  }

  @Test
  void plansOnlyWhatItIsLimitedTo() {
    Graph<GraphNode, Location> graph = new PlanGraphBuilder(keys).project(project)
        .state(state("builds.old"))
        .only(Set.of(new ResourceAddress("workloads.web")))
        .build()
        .await()
        .getGraph();

    assertThat(order(graph)).containsExactly("workloads.web");
  }

  @Test
  void failsToPlanTheReplacementOfAResourceThatIsNowhere() {
    assertThat(new PlanGraphBuilder(keys).replace(Set.of(new ResourceAddress("workloads.wether")))
        .project(project)
        .state(state())
        .build()
        .cause()).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("workloads.wether is neither a resource of the target {os=linux, env=dev} nor in the state.");
  }

  @Test
  void destroysWhatTheStateHoldsWhatDependsOnAResourceFirst() {
    Graph<GraphNode, Location> graph = new DestroyGraphBuilder(keys).project(project)
        .state(state("artifacts.java", "workloads.web", "builds.old"))
        .build()
        .await()
        .getGraph();

    assertThat(order(graph)).containsExactly("builds.old", "workloads.web", "artifacts.java");
    assertThat(node(graph, "workloads.web")).isInstanceOf(DestroyableResource.class);
  }

  @Test
  void destroysNothingThatTheStateDoesNotHold() {
    Graph<GraphNode, Location> graph = new DestroyGraphBuilder(keys).project(project)
        .state(state("artifacts.java"))
        .build()
        .await()
        .getGraph();

    assertThat(order(graph)).containsExactly("artifacts.java");
  }

  @Test
  void appliesEachChangeOfThePlanTheDeletionsFirst() {
    Plan plan = plan(3, change("builds.old", ChangeAction.DELETE), change("workloads.web", ChangeAction.REPLACE));

    Graph<GraphNode, Location> graph = new ApplyGraphBuilder(keys).plan(plan)
        .project(project)
        .state(state("builds.old"))
        .build()
        .await()
        .getGraph();

    assertThat(order(graph)).containsExactly("builds.old", "workloads.web");
    assertThat(node(graph, "builds.old")).isInstanceOf(OrphanResource.class);
    assertThat(node(graph, "workloads.web")).isInstanceOf(ApplyableResource.class);
    assertThat(graph.getDependencies(node(graph, "workloads.web"))).containsExactly(node(graph, "builds.old"));
  }

  @Test
  void destroysAResourceOfTheModelThatThePlanDeletes() {
    Plan plan = plan(3, change("workloads.web", ChangeAction.DELETE), change("artifacts.java", ChangeAction.DELETE));

    Graph<GraphNode, Location> graph = new ApplyGraphBuilder(keys).plan(plan)
        .project(project)
        .state(state("artifacts.java", "workloads.web"))
        .build()
        .await()
        .getGraph();

    assertThat(order(graph)).containsExactly("workloads.web", "artifacts.java");
    assertThat(graph.getNodes()).allMatch(DestroyableResource.class::isInstance);
  }

  @Test
  void failsToApplyAPlanMadeAtAnotherSerial() {
    assertThat(new ApplyGraphBuilder(keys).plan(plan(2)).project(project).state(state()).build().cause())
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("The state changed since the plan: its serial is 3, and the plan was made at 2.");
  }

  @Test
  void failsToApplyWithoutAPlan() {
    assertThat(new ApplyGraphBuilder(keys).project(project).state(state()).build().cause())
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("An apply graph needs a plan, and has no plan.");
  }
}
