package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.BuildInputs;
import dev.cloudeko.model.annotation.BuildOutputs;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.SearchPath;
import dev.cloudeko.model.annotation.WorkingDirectory;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class BuildTest {

  private Resource jar(Project project) {
    return project.getResources().get(new ResourceAddress("builds.jar"));
  }

  private List<Object> items(Value<?> list) {
    return ((ValueList<?>) list).getItems().stream().map(item -> (Object) ((Literal<?>) item).getValue()).toList();
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void readsEveryKeyOfABuild(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + """
        builds:
          jar:
            dir: weather
            command: [mvn, -q, package]
            path: [tools/bin, tools/node]
            env: {MAVEN_OPTS: -Xmx1g, CI: "true"}
            inputs: [src/**, pom.xml]
            outputs: [target/weather.jar]
        """));

    assertThat(valueOf(jar.getAnnotation(WorkingDirectory.class).path())).isEqualTo("weather");
    assertThat(items(jar.getAnnotation(Command.class).arguments())).containsExactly("mvn", "-q", "package");
    assertThat(items(jar.getAnnotation(SearchPath.class).folders())).containsExactly("tools/bin", "tools/node");
    assertThat(jar.getAnnotations(EnvironmentVariable.class)).extracting(EnvironmentVariable::name).containsExactly(
        "MAVEN_OPTS", "CI");
    assertThat(jar.getAnnotations(EnvironmentVariable.class)).extracting(variable -> valueOf(variable.value()))
        .containsExactly("-Xmx1g", "true");
    assertThat(items(jar.getAnnotation(BuildInputs.class).globs())).containsExactly("src/**", "pom.xml");
    assertThat(items(jar.getAnnotation(BuildOutputs.class).globs())).containsExactly("target/weather.jar");
  }

  @Test
  void keepsTheDefaultInputsAndTheGlobsThatTakeFilesOut(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + """
        builds:
          jar: {inputs: [$DEFAULT, "!README.md", "!docs/**"]}
        """));

    assertThat(items(jar.getAnnotation(BuildInputs.class).globs())).containsExactly("$DEFAULT", "!README.md",
        "!docs/**");
  }

  @Test
  void readsEveryItemOfAListWrittenAsABlock(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + """
        builds:
          jar:
            outputs:
              - target/*.jar
              - target/lib/**
        """));

    assertThat(items(jar.getAnnotation(BuildOutputs.class).globs())).containsExactly("target/*.jar", "target/lib/**");
  }

  @Test
  void readsAnEmptyListOfOutputs(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + "builds:\n  jar: {outputs: []}\n"));

    assertThat(items(jar.getAnnotation(BuildOutputs.class).globs())).isEmpty();
  }

  @Test
  void leavesOutTheKeysThatAreNotWritten(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + "builds:\n  jar: {dir: weather}\n"));

    assertThat(jar.getAnnotations()).hasSize(1);
    assertThat(jar.getAnnotation(BuildInputs.class)).isNull();
    assertThat(jar.getAnnotation(SearchPath.class)).isNull();
  }

  @Test
  void readsAFolderOfAnArtifactIntoItsPath(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + """
        artifacts:
          node: {path: node}
        builds:
          jar: {path: ["${artifacts.node.dir}/bin"]}
        """));

    assertThat(((ValueList<?>) jar.getAnnotation(SearchPath.class).folders()).getItems().getFirst())
        .isInstanceOfSatisfying(Text.class, text -> assertThat(text).hasToString("${artifacts.node.dir}/bin"));
  }

  @Test
  void readsTheFolderOfAnotherBuild(ProjectFiles files) throws IOException, TimeoutException {
    Resource jar = jar(files.read(files.getHeader() + """
        builds:
          jar: {dir: "${builds.frontend.dir}"}
          frontend: {dir: frontend}
        """));

    assertThat(jar.getAnnotation(WorkingDirectory.class).path()).hasToString("${builds.frontend.dir}");
  }

  @Test
  void failsOnACommandThatIsNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {command: mvn package}\n")).hasMessage(files.at(
        13, 18) + "builds.jar.command must be a list of text.");
  }

  @Test
  void failsOnAnItemOfACommandThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {command: [mvn, [package]]}\n")).hasMessage(
        files.at(13, 24) + "builds.jar.command[1] must be text.");
  }

  @Test
  void failsOnInputsThatAreNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {inputs: {src: all}}\n")).hasMessage(files.at(
        13, 17) + "builds.jar.inputs must be a list of text.");
  }

  @Test
  void failsOnOutputsThatAreNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {outputs: target/weather.jar}\n")).hasMessage(
        files.at(13, 18) + "builds.jar.outputs must be a list of text.");
  }

  @Test
  void failsOnAPathThatIsNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {path: tools/bin}\n")).hasMessage(files.at(13,
        15) + "builds.jar.path must be a list of text.");
  }

  @Test
  void failsOnAFolderOfAPathThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {path: [tools, 1]}\n")).hasMessage(files.at(13,
        23) + "builds.jar.path[1] must be text.");
  }

  @Test
  void failsOnAnEnvironmentThatIsNoMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {env: [CI]}\n")).hasMessage(files.at(13, 14)
        + "builds.jar.env must be a mapping.");
  }

  @Test
  void failsOnAVariableOfItsEnvironmentThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {env: {CI: [yes]}}\n")).hasMessage(files.at(13,
        19) + "builds.jar.env.CI must be text.");
  }

  @Test
  void failsOnADirThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "builds:\n  jar: {dir: [weather]}\n")).hasMessage(files.at(13,
        14) + "builds.jar.dir must be text.");
  }
}
