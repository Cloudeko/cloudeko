package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.SelfReference;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.model.value.VariableReference;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(VertxExtension.class)
class ReferenceTest {

  private Value<String> env(Project project, String workload) {
    return project.getResources()
        .get(new ResourceAddress("workloads", workload))
        .getAnnotation(EnvironmentVariable.class)
        .value();
  }

  private String workload(String environmentValue) {
    return """
        artifacts:
          app: {path: app}
        variables:
          units: {type: string}
        workloads:
          web:
            env: {VALUE: "%s"}
        """.formatted(environmentValue);
  }

  @Test
  void readsAVariable(ProjectFiles files) throws IOException, TimeoutException {
    Text text = (Text) env(files.read(files.getHeader() + workload("${var.units}")), "web");

    assertThat(text.getParts()).containsExactly(new VariableReference("units"));
  }

  @ParameterizedTest
  @CsvSource({ "os", "arch", "env" })
  void readsALabelOfTheTarget(String label, ProjectFiles files) throws IOException, TimeoutException {
    Text text = (Text) env(files.read(files.getHeader() + workload("${target." + label + "}")), "web");

    assertThat(text.getParts()).containsExactly(new TargetReference(label));
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      artifacts.app.dir    | artifacts.app | dir    | TEXT
      artifacts.app.digest | artifacts.app | digest | TEXT
      builds.jar.dir       | builds.jar    | dir    | TEXT
      builds.jar.key       | builds.jar    | key    | TEXT
      builds.jar.digest    | builds.jar    | digest | TEXT
      secrets.token.value  | secrets.token | value  | TEXT
      workloads.db.data    | workloads.db  | data   | TEXT
      """)
  void readsAnAttributeOfAResource(String reference, String address, String attribute, ValueType type,
      ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + workload("${" + reference + "}") + """
          db: {run: always}
        builds:
          jar: {dir: app}
        secrets:
          token: {}
        """);

    assertThat(((Text) env(project, "web")).getParts()).containsExactly(new AttributeReference<>(new ResourceAddress(
        address), attribute, type));
  }

  @Test
  void readsAReferenceToAResourceWrittenBelowIt(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        workloads:
          client: {env: {URL: "${workloads.web.data}"}}
          web: {run: always}
        """);

    assertThat(((Text) env(project, "client")).getParts()).containsExactly(new AttributeReference<>(
        new ResourceAddress("workloads.web"), "data", ValueType.TEXT));
  }

  @Test
  void readsSelfAsAnAttributeOfItsOwnResource(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "workloads:\n  web: {env: {DATA: \"${self.data}\"}}\n");

    assertThat(((Text) env(project, "web")).getParts()).containsExactly(new SelfReference<>("data", ValueType.TEXT));
  }

  @Test
  void readsTheRuntimeFolderOfItsOwnWorkloadAndOfAnother(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        workloads:
          state: {env: {SOCKET: "${self.runtime}/state.sock"}}
          web: {env: {STATE_SOCKET: "${workloads.state.runtime}/state.sock"}}
        """);

    assertThat(((Text) env(project, "state")).getParts().getFirst()).isEqualTo(new SelfReference<>("runtime",
        ValueType.TEXT));
    assertThat(env(project, "state")).hasToString("${self.runtime}/state.sock");
    assertThat(((Text) env(project, "web")).getParts().getFirst()).isEqualTo(new AttributeReference<>(
        new ResourceAddress("workloads.state"), "runtime", ValueType.TEXT));
    assertThat(env(project, "web")).hasToString("${workloads.state.runtime}/state.sock");
  }

  @Test
  void failsOnAResourceThatDoesNotExist(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${artifacts.jdk.dir}"))).hasMessage(files.at(18, 19)
        + "${artifacts.jdk.dir}: artifacts.jdk does not exist.");
  }

  @Test
  void failsOnASectionThatDoesNotExist(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${components.app.url}"))).hasMessage(files.at(18, 19)
        + "${components.app.url}: components.app does not exist.");
  }

  @Test
  void failsOnAnAttributeItsResourceDoesNotHave(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${artifacts.app.url}"))).hasMessage(files.at(18, 19)
        + "${artifacts.app.url}: artifacts has no attribute url.");
  }

  @Test
  void failsOnAVariableThatIsNotDeclared(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${var.memory}"))).hasMessage(files.at(18, 19)
        + "${var.memory}: the variable memory is not declared in variables.");
  }

  @Test
  void failsOnSelfOutsideAResource(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        variables:
          units: {type: string, default: "${self.data}"}
        """)).hasMessage(files.at(13, 35) + "${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnSelfThatNamesAnAttributeItsResourceDoesNotHave(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web: {env: {A: \"${self.dir}\"}}\n")).hasMessage(
        files.at(13, 19) + "${self.dir}: workloads has no attribute dir.");
  }
}
