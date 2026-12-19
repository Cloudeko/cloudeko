package dev.cloudeko.engine.tests.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.plan.impl.ResourceGraphImpl;
import dev.cloudeko.engine.plan.internal.ResourceGraph;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ResourceGraphTest {

  private final Map<String, Map<String, Location>> dependencies = new LinkedHashMap<>();

  private void add(String address, Object... dependenciesAndLines) {
    Map<String, Location> found = new LinkedHashMap<>();
    for (int index = 0; index < dependenciesAndLines.length; index += 2) {
      found.put((String) dependenciesAndLines[index],
          new Location("cloudeko.yaml", (Integer) dependenciesAndLines[index + 1], 5));
    }
    dependencies.put(address, found);
  }

  @Test
  void putsWhatAResourceDependsOnBeforeIt() {
    add("workloads.frontend", "workloads.weather", 20);
    add("workloads.weather", "artifacts.java", 10);
    add("artifacts.java");

    assertThat(new ResourceGraphImpl(dependencies).getOrder()).containsExactly("artifacts.java", "workloads.weather",
        "workloads.frontend");
  }

  @Test
  void keepsTheOrderOfTheFileOtherwise() {
    add("artifacts.node");
    add("artifacts.java");
    add("files.routes");

    assertThat(new ResourceGraphImpl(dependencies).getOrder()).containsExactly("artifacts.node", "artifacts.java",
        "files.routes");
  }

  @Test
  void givesTheDependenciesAndTheDependentsOfAResource() {
    add("artifacts.java");
    add("workloads.weather", "artifacts.java", 10);
    add("workloads.migrate", "artifacts.java", 12);

    ResourceGraph graph = new ResourceGraphImpl(dependencies);

    assertThat(graph.getDependencies("workloads.weather")).containsExactly("artifacts.java");
    assertThat(graph.getDependencies("artifacts.java")).isEmpty();
    assertThat(graph.getDependents("artifacts.java")).containsExactly("workloads.weather", "workloads.migrate");
    assertThat(graph.getDependents("workloads.weather")).isEmpty();
  }

  @Test
  void reachesWhatDependsOnAResourceThroughOtherResources() {
    add("artifacts.java");
    add("workloads.weather", "artifacts.java", 10);
    add("workloads.frontend", "workloads.weather", 20);
    add("files.routes", "workloads.frontend", 30);
    add("artifacts.node");

    ResourceGraph graph = new ResourceGraphImpl(dependencies);

    assertThat(graph.reach(Set.of("workloads.weather"))).containsExactly("workloads.weather", "workloads.frontend",
        "files.routes");
    assertThat(graph.reach(Set.of("artifacts.node"))).containsExactly("artifacts.node");
    assertThat(graph.reach(Set.of())).isEmpty();
  }

  @Test
  void failsOnACycleOfTwoAtItsFirstReference() {
    add("workloads.first", "workloads.second", 14);
    add("workloads.second", "workloads.first", 20);

    Throwable failure = catchThrowable(() -> new ResourceGraphImpl(dependencies));

    assertThat(failure).isInstanceOf(ConfigException.class).hasMessage("cloudeko.yaml:14:5: a cycle: workloads.first "
        + "refers to workloads.second at line 14, workloads.second refers to workloads.first at line 20.");
    assertThat(((ConfigException) failure).getLocation()).isEqualTo(new Location("cloudeko.yaml", 14, 5));
  }

  @Test
  void failsOnACycleOfThreeBehindAnotherResource() {
    add("workloads.start", "workloads.a", 5);
    add("workloads.a", "workloads.b", 10);
    add("workloads.b", "workloads.c", 15);
    add("workloads.c", "workloads.a", 20);

    assertThat(catchThrowable(() -> new ResourceGraphImpl(dependencies))).hasMessage("cloudeko.yaml:10:5: a cycle: "
        + "workloads.a refers to workloads.b at line 10, workloads.b refers to workloads.c at line 15, workloads.c "
        + "refers to workloads.a at line 20.");
  }

  @Test
  void failsOnAResourceThatDependsOnItself() {
    add("workloads.loop", "workloads.loop", 7);

    assertThat(catchThrowable(() -> new ResourceGraphImpl(dependencies))).hasMessage("cloudeko.yaml:7:5: a cycle: "
        + "workloads.loop refers to workloads.loop at line 7.");
  }

  @Test
  void acceptsADiamond() {
    add("artifacts.java");
    add("workloads.a", "artifacts.java", 1);
    add("workloads.b", "artifacts.java", 2);
    add("workloads.c", "workloads.a", 3, "workloads.b", 4);

    assertThat(new ResourceGraphImpl(dependencies).getOrder()).containsExactly("artifacts.java", "workloads.a",
        "workloads.b", "workloads.c");
  }
}
