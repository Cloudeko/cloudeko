package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.RestartPolicy;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.StopTimeout;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueType;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WorkloadTest {

  private Resource web(Project project) {
    return project.getResources().get(new ResourceAddress("workloads.web"));
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void readsHowItRunsAndStops(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = web(files.read(files.getHeader() + "workloads:\n  web: {run: always, stop: 5s}\n"));

    assertThat(valueOf(web.getAnnotation(RestartPolicy.class).run())).isEqualTo("always");
    assertThat(valueOf(web.getAnnotation(StopTimeout.class).duration())).isEqualTo("5s");
  }

  @Test
  void readsItsCommandFolderAndPath(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = web(files.read(files.getHeader() + """
        artifacts:
          node: {path: node}
        workloads:
          web:
            command: [node, server.js]
            dir: "${self.data}"
            path: ["${artifacts.node.dir}/bin", /usr/local/bin]
        """));

    assertThat(((ValueList<?>) web.getAnnotation(Command.class).arguments()).getItems()).extracting(this::valueOf)
        .containsExactly("node", "server.js");
    assertThat(web.getAnnotation(WorkingDirectory.class).path()).hasToString("${self.data}");
    ValueList<?> path = (ValueList<?>) web.getAnnotation(SearchPath.class).folders();
    assertThat(path.getItems().getFirst()).isInstanceOfSatisfying(Text.class, text -> assertThat(text).hasToString(
        "${artifacts.node.dir}/bin"));
    assertThat(valueOf(path.getItems().getLast())).isEqualTo("/usr/local/bin");
  }

  @Test
  void readsEachVariableOfItsEnvironment(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "workloads:\n  web:\n    env: {A: a, B: \"8080\"}\n");

    assertThat(web(project).getAnnotations(EnvironmentVariable.class)).extracting(EnvironmentVariable::name)
        .containsExactly("A", "B");
    assertThat(web(project).getAnnotations(EnvironmentVariable.class)).extracting(variable -> valueOf(variable
        .value())).containsExactly("a", "8080");
  }

  @Test
  void declaresItsAttributes(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = web(files.read(files.getHeader() + "workloads:\n  web: {run: always}\n"));

    assertThat(web.getAttributes()).containsAllEntriesOf(Map.of("data", ValueType.TEXT, "pid", ValueType.INTEGER,
        "exit", ValueType.INTEGER));
  }

  @Test
  void failsOnAnEnvironmentThatIsNoMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    env: [A]\n")).hasMessage(files.at(14, 10)
        + "workloads.web.env must be a mapping.");
  }

  @Test
  void failsOnAVariableOfItsEnvironmentThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    env: {PORT: 8080}\n")).hasMessage(files
        .at(14, 17) + "workloads.web.env.PORT must be text.");
  }

  @Test
  void failsOnACommandThatIsNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    command: node server.js\n")).hasMessage(
        files.at(14, 14) + "workloads.web.command must be a list of text.");
  }

  @Test
  void failsOnAPathThatIsNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    path: /usr/bin\n")).hasMessage(files.at(
        14, 11) + "workloads.web.path must be a list of text.");
  }

  @Test
  void failsOnARunThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    run: [always]\n")).hasMessage(files.at(
        14, 10) + "workloads.web.run must be text.");
  }

  @Test
  void failsOnAStopThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    stop: 10\n")).hasMessage(files.at(14, 11)
        + "workloads.web.stop must be text.");
  }
}
