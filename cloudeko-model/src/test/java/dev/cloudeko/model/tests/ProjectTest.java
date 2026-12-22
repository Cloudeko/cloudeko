package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.VariableDefinition;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.VariableReference;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProjectTest {

  @Test
  void keepsItsResourcesByAddressInTheOrderTheyWereAdded() {
    Project project = new Project().add(new Workload("web")).add(new Artifact("java")).add(new Artifact("node"));

    assertThat(project.getResources().keySet()).extracting(Object::toString).containsExactly("workloads.web", "artifacts.java",
        "artifacts.node");
  }

  @Test
  void failsOnASecondResourceAtTheSameAddress() {
    Project project = new Project().add(new Workload("web"));

    assertThat(catchThrowable(() -> project.add(new Workload("web")))).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The project has workloads.web already.");
    assertThat(project.getResources()).hasSize(1);
  }

  @Test
  void takesResourcesOfTheSameNameInOtherSections() {
    assertThat(new Project().add(new Workload("web")).add(new Artifact("web")).getResources().keySet()).extracting(
        Object::toString).containsOnly("workloads.web", "artifacts.web");
  }

  @Test
  void keepsItsDeclarationsInTheirOrder() {
    EnvironmentDefinition dev = new EnvironmentDefinition("dev", EnvironmentMode.LIVE, Map.of("units",
        new Literal<>("imperial")));
    EnvironmentDefinition production = new EnvironmentDefinition("production", EnvironmentMode.IMMUTABLE, Map.of());
    Project project = new Project().setName("weather")
        .setVersion("1.0.0")
        .addLabel("os", List.of("linux", "windows"))
        .addLabel("arch", List.of("x64"))
        .addTarget(Map.of("os", "linux", "arch", "x64"))
        .addTarget(Map.of("os", "windows", "arch", "x64"))
        .addEnvironment(dev)
        .addEnvironment(production)
        .addVariable(new VariableDefinition("units", "metric"))
        .addFile("cloudeko.yaml")
        .addFile("dev.vars.yaml");

    assertThat(project.getName()).isEqualTo("weather");
    assertThat(project.getVersion()).isEqualTo("1.0.0");
    assertThat(project.getLabels()).containsExactly(Map.entry("os", List.of("linux", "windows")), Map.entry("arch",
        List.of("x64")));
    assertThat(project.getTargets()).containsExactly(Map.of("os", "linux", "arch", "x64"), Map.of("os", "windows",
        "arch", "x64"));
    assertThat(project.getEnvironments().keySet()).containsExactly("dev", "production");
    assertThat(project.getEnvironments().get("dev").values()).containsOnlyKeys("units");
    assertThat(project.getVariables().get("units").getReference()).isEqualTo(new VariableReference("units"));
    assertThat(project.getFiles()).containsExactly("cloudeko.yaml", "dev.vars.yaml");
  }

  @Test
  void hasNoDeclarationsWhenNewlyMade() {
    Project project = new Project();

    assertThat(project.getName()).isNull();
    assertThat(project.getVersion()).isNull();
    assertThat(project.getLabels()).isEmpty();
    assertThat(project.getTargets()).isEmpty();
    assertThat(project.getEnvironments()).isEmpty();
    assertThat(project.getVariables()).isEmpty();
    assertThat(project.getResources()).isEmpty();
    assertThat(project.getFiles()).isEmpty();
  }

  @Test
  void givesViewsThatCannotBeChanged() {
    Project project = new Project().add(new Workload("web"));

    assertThat(catchThrowable(() -> project.getResources().clear())).isInstanceOf(
        UnsupportedOperationException.class);
    assertThat(catchThrowable(() -> project.getTargets().add(Map.of()))).isInstanceOf(
        UnsupportedOperationException.class);
  }
}
