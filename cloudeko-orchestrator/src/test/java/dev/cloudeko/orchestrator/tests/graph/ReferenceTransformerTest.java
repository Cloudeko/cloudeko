package dev.cloudeko.orchestrator.tests.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.graph.Graph;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Selector;
import dev.cloudeko.model.VariableDefinition;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluator;
import dev.cloudeko.orchestrator.graph.GraphNode;
import dev.cloudeko.orchestrator.graph.PlannableResource;
import dev.cloudeko.orchestrator.graph.ProjectTransformer;
import dev.cloudeko.orchestrator.graph.ReferenceTransformer;
import dev.cloudeko.orchestrator.tests.evaluation.ProjectEvaluator;
import dev.cloudeko.plan.Target;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class ReferenceTransformerTest {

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

  ReferenceTransformerTest() {
    windows.setWhen(new Selector(Map.of("os", Set.of("windows"))));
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

  private void plannable() {
    new ProjectTransformer(project, keys, resource -> new PlannableResource(resource, false)).transform(graph);
  }

  private void references() {
    new ReferenceTransformer(project, keys).transform(graph);
  }

  @Test
  void makesAResourceDependOnWhatItsKeysRead() {
    plannable();

    references();

    assertThat(dependencies("workloads.web")).containsExactly("artifacts.java");
    assertThat(dependencies("workloads.proxy")).containsExactly("workloads.web");
    assertThat(dependencies("artifacts.java")).isEmpty();
  }

  @Test
  void makesAResourceDependOnWhatTheVariablesItReadsRead() {
    Workload client = new Workload("client").setRun("once").setDir(new Text("%s", new VariableDefinition("home",
        "/").getReference()));
    Project read = new Project().addTarget(Map.of("os", "linux")).add(java).add(client).addVariable(
        new VariableDefinition("home", null, null)).addVariable(new VariableDefinition("unused", "x"));
    KeyEvaluator resolving = new ProjectEvaluator(read).keys(target, Map.of("home", java.getDir()));
    new ProjectTransformer(read, resolving, resource -> new PlannableResource(resource, false)).transform(graph);

    new ReferenceTransformer(read, resolving).transform(graph);

    assertThat(dependencies("workloads.client")).containsExactly("artifacts.java");
  }

  @Test
  void makesAResourceDependOnWhatItWaitsFor() {
    Workload migrate = new Workload("migrate").setRun("once");
    Workload server = new Workload("server").setRun("always").waitFor(migrate);
    Project waiting = new Project().addTarget(Map.of("os", "linux")).add(server).add(migrate);
    KeyEvaluator resolving = new ProjectEvaluator(waiting).keys(target, (SecretKey) null);
    new ProjectTransformer(waiting, resolving, resource -> new PlannableResource(resource, false)).transform(graph);

    new ReferenceTransformer(waiting, resolving).transform(graph);

    assertThat(dependencies("workloads.server")).containsExactly("workloads.migrate");
    assertThat(nodes()).containsExactly("workloads.migrate", "workloads.server");
  }

  @Test
  void failsOnAWaitForThatNamesNothingForTheTarget() {
    Workload client = new Workload("client").setRun("once").waitFor(windows);
    Project waiting = new Project().addTarget(Map.of("os", "linux")).add(windows).add(client);
    KeyEvaluator resolving = new ProjectEvaluator(waiting).keys(target, (SecretKey) null);
    new ProjectTransformer(waiting, resolving, resource -> new PlannableResource(resource, false)).transform(graph);

    assertThat(catchThrowable(() -> new ReferenceTransformer(waiting, resolving).transform(graph)))
        .isInstanceOf(ProjectException.class).hasMessage(
            "workloads.client.wait_for names artifacts.windows, which does not exist for the target "
                + "{os=linux, env=dev}.");
  }

  @Test
  void failsOnACycleOfReferences() {
    Workload first = new Workload("first").setRun("always");
    Workload second = new Workload("second").setRun("always").setDir(first.getData());
    first.setDir(second.getData());
    Project cycle = new Project().addTarget(Map.of("os", "linux")).add(first).add(second);
    KeyEvaluator resolving = new ProjectEvaluator(cycle).keys(target, (SecretKey) null);
    new ProjectTransformer(cycle, resolving, resource -> new PlannableResource(resource, false)).transform(graph);

    assertThat(catchThrowable(() -> new ReferenceTransformer(cycle, resolving).transform(graph)))
        .isInstanceOf(ProjectException.class).hasMessage("a cycle: workloads.first "
            + "refers to workloads.second, workloads.second refers to workloads.first.");
  }

  @Test
  void connectsNoResourceThatHasNoNode() {
    new ProjectTransformer(project, keys, resource -> resource == java ? null
        : new PlannableResource(resource,
            false))
        .transform(graph);

    references();

    assertThat(dependencies("workloads.web")).isEmpty();
  }
}
