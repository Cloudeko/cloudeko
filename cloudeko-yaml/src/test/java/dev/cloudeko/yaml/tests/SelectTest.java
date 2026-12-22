package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SelectTest {

  private Value<String> url(Project project) {
    return project.getResources().get(new ResourceAddress("artifacts.java")).getAnnotation(Download.class).url();
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void readsASelectWithItsEntriesAndDefault(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java:
            url:
              select:
                - when: {os: linux}
                  value: linux.tar.gz
                - when: {os: windows, arch: [x64, arm64]}
                  value: windows.zip
                - default: other.tar.gz
        """);

    Select<?> select = (Select<?>) url(project);
    assertThat(select.getLocation()).isEqualTo(new Location(files.getFile(), 15, 7));
    assertThat(select.getEntries()).extracting(entry -> entry.when().labels()).containsExactly(Map.of("os", Set.of(
        "linux")), Map.of("os", Set.of("windows"), "arch", Set.of("x64", "arm64")));
    assertThat(select.getEntries()).extracting(entry -> valueOf(entry.value())).containsExactly("linux.tar.gz",
        "windows.zip");
    assertThat(select.getEntries().getFirst().when().location()).isEqualTo(new Location(files.getFile(), 16, 17));
    assertThat(valueOf(select.getDefault())).isEqualTo("other.tar.gz");
  }

  @Test
  void readsASelectWithoutADefault(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: linux}, value: linux.tar.gz}]}
        """);

    assertThat(((Select<?>) url(project)).getDefault()).isNull();
  }

  @Test
  void readsASelectWithOnlyADefault(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{default: any.tar.gz}]}
        """);

    assertThat(((Select<?>) url(project)).getEntries()).isEmpty();
    assertThat(valueOf(((Select<?>) url(project)).getDefault())).isEqualTo("any.tar.gz");
  }

  @Test
  void readsASelectInAList(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        workloads:
          web:
            command: [run, {select: [{when: {os: linux}, value: a}, {default: b}]}]
        """);

    assertThat(((ValueList<?>) project.getResources()
        .get(new ResourceAddress("workloads.web"))
        .getAnnotation(Command.class)
        .arguments()).getItems().get(1)).isInstanceOf(Select.class);
  }

  @Test
  void readsEachValueOfASelectWithTheTypeOfItsKey(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java:
            strip: {select: [{when: {os: linux}, value: 1}, {default: 0}]}
            path: java
        """);

    Select<?> strip = (Select<?>) project.getResources()
        .get(new ResourceAddress("artifacts.java"))
        .getAnnotation(Strip.class)
        .levels();
    assertThat(valueOf(strip.getEntries().getFirst().value())).isEqualTo(1);
    assertThat(valueOf(strip.getDefault())).isEqualTo(0);
  }

  @Test
  void failsOnAValueOfASelectOfAnotherTypeThanItsKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            strip: {select: [{when: {os: linux}, value: one}]}
        """)).hasMessage(files.at(14, 49) + "artifacts.java.strip must be an integer.");
  }

  @Test
  void failsOnASelectBesideOtherKeys(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{default: a}], other: b}
        """)).hasMessage(files.at(14, 10) + "select must be the only key of its mapping.");
  }

  @Test
  void failsOnASelectThatIsNotAList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: a}
        """)).hasMessage(files.at(14, 19) + "select must be a list.");
  }

  @Test
  void failsOnASelectWithNoEntries(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: []}
        """)).hasMessage(files.at(14, 10) + "select has no entries.");
  }

  @Test
  void failsOnAnEntryThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [a]}
        """)).hasMessage(files.at(14, 20) + "an entry of select must be a mapping.");
  }

  @Test
  void failsOnAnEntryWithAnUnknownKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: linux}, value: a, then: b}]}
        """)).hasMessage(files.at(14, 56) + "an entry of select has an unknown key then.");
  }

  @Test
  void failsOnAnEntryWithoutWhen(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{value: a}]}
        """)).hasMessage(files.at(14, 20) + "an entry of select has no when.");
  }

  @Test
  void failsOnAnEntryWithoutValue(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: linux}}]}
        """)).hasMessage(files.at(14, 20) + "an entry of select has no value.");
  }

  @Test
  void failsOnASecondDefault(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{default: a}, {default: b}]}
        """)).hasMessage(files.at(14, 34) + "select has a second default.");
  }

  @Test
  void failsOnADefaultWithAnotherKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{default: a, value: b}]}
        """)).hasMessage(files.at(14, 40) + "the default entry of select has an unknown key value.");
  }
}
