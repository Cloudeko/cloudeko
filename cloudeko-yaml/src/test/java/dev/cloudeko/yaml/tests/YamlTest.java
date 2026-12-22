package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.Description;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.ProjectPath;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.file.FileSystemException;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class YamlTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private Resource resource(Project project, String address) {
    return project.getResources().get(new ResourceAddress(address));
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void keepsTheLineAndColumnOfEveryValue(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        workloads:
          web:
            command: [run, --port, "8080"]
            env:
              NAME: value
        """);

    ValueList<?> command = (ValueList<?>) resource(project, "workloads.web").getAnnotation(Command.class).arguments();
    EnvironmentVariable name = resource(project, "workloads.web").getAnnotation(EnvironmentVariable.class);
    assertThat(resource(project, "workloads.web").getLocation()).isEqualTo(new Location(files.getFile(), 14, 5));
    assertThat(command.getLocation()).isEqualTo(new Location(files.getFile(), 14, 14));
    assertThat(command.getItems()).extracting(Value::getLocation).containsExactly(new Location(files.getFile(), 14, 15),
        new Location(files.getFile(), 14, 20), new Location(files.getFile(), 14, 29));
    assertThat(command.getItems()).extracting(this::valueOf).containsExactly("run", "--port", "8080");
    assertThat(name.name()).isEqualTo("NAME");
    assertThat(valueOf(name.value())).isEqualTo("value");
    assertThat(name.value().getLocation()).isEqualTo(new Location(files.getFile(), 16, 13));
  }

  @Test
  void keepsTheLinesOfABlockOfText(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        secrets:
          token:
            description: |
              first
              second
        """);

    Value<String> description = resource(project, "secrets.token").getAnnotation(Description.class).text();
    assertThat(valueOf(description)).isEqualTo("first\nsecond\n");
    assertThat(description.getLocation()).isEqualTo(new Location(files.getFile(), 14, 18));
  }

  @Test
  void readsAPlainNumberAsAnInteger(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "artifacts:\n  java: {path: jdk, strip: 1}\n");

    assertThat(valueOf(resource(project, "artifacts.java").getAnnotation(Strip.class).levels())).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = { "1.5", "true", "one", "[1]" })
  void failsOnAnIntegerKeyThatIsNoInteger(String strip, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: {path: jdk, strip: " + strip + "}\n"))
        .hasMessage(files.at(13, 28) + "artifacts.java.strip must be an integer.");
  }

  @Test
  void failsOnAQuotedNumberForAnIntegerKeyAtItsFirstCharacter(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: {path: jdk, strip: \"1\"}\n")).hasMessage(
        files.at(13, 29) + "artifacts.java.strip must be an integer.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "1", "false", "0.5", "[a]", "{a: b}" })
  void failsOnATextKeyThatIsNoText(String path, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: {path: " + path + "}\n")).hasMessage(files
        .at(13, 16) + "artifacts.java.path must be text.");
  }

  @Test
  void keepsQuotedNullAndEmptyTextAsText(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java: {path: "null"}
          node: {url: ""}
        """);

    assertThat(valueOf(resource(project, "artifacts.java").getAnnotation(ProjectPath.class).path())).isEqualTo("null");
    assertThat(valueOf(resource(project, "artifacts.node").getAnnotation(Download.class).url())).isEqualTo("");
  }

  @ParameterizedTest
  @ValueSource(strings = { "~", "null", "" })
  void failsOnAMissingValue(String value, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java:\n    strip: " + value + "\n"))
        .hasMessageStartingWith(files.getFile() + ":14:")
        .hasMessageEndingWith(": a value is missing.");
  }

  @Test
  void failsOnAKeyWrittenTwice(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            strip: 1
            strip: 2
        """)).hasMessage(files.at(15, 5) + "the key strip appears twice.");
  }

  @Test
  void failsOnAResourceWrittenTwice(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java: {path: jdk}
          java: {path: jre}
        """)).hasMessage(files.at(14, 3) + "the key java appears twice.");
  }

  @Test
  void failsOnAKeyThatIsNotText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            ? [a, b]
            : c
        """)).hasMessage(files.at(14, 7) + "a key must be text.");
  }

  @Test
  void failsOnYamlThatDoesNotParseAndSaysWhere(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        workloads:
          web:
            command: [run
        """)).hasMessageStartingWith(files.getFile() + ":15:").hasMessageContaining("expected ',' or ']'");
  }

  @Test
  void keepsTheValuesOfYamlThatDoesNotParseOutOfItsMessage(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        workloads:
          web:
            env: {TOKEN: 'hunter2
        """)).hasMessageStartingWith(files.getFile() + ":").hasMessageNotContaining("hunter2");
  }

  @Test
  void failsOnTwoDocuments(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "---\nname: second\n")).hasMessage(files.at(12, 1)
        + "expected a single document in the stream, but found another document.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "# nothing yet\n" })
  void failsOnAnEmptyFile(String content, ProjectFiles files) {
    assertThat(files.readFailure(content)).hasMessage(files.at(1, 1) + "cloudeko.yaml is empty.");
  }

  @Test
  void failsOnAFileThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure("- name\n")).hasMessage(files.at(1, 1) + "cloudeko.yaml must be a mapping.");
  }

  @Test
  void failsAsTheFileSystemDoesOnAMissingFile(ProjectFiles files) {
    assertThat(catchThrowable(() -> ProjectReader.create(files.getVertx())
        .read(files.getFolder().resolve("missing").toString())
        .await(TIMEOUT))).isInstanceOf(FileSystemException.class);
  }
}
