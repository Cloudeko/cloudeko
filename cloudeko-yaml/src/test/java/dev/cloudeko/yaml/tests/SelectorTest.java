package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.value.Select;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SelectorTest {

  @Test
  void failsOnAWhenThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: linux, value: a}]}
        """)).hasMessage(files.at(14, 27) + "when must be a mapping.");
  }

  @Test
  void failsOnAWhenThatNamesNoLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {}, value: a}]}
        """)).hasMessage(files.at(14, 27) + "a selector names no label.");
  }

  @Test
  void failsOnALabelWithNoValueToMatch(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: []}, value: a}]}
        """)).hasMessage(files.at(14, 32) + "the label os has no value to match.");
  }

  @Test
  void failsOnALabelValueThatIsNotText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: {name: linux}}, value: a}]}
        """)).hasMessage(files.at(14, 32) + "a value of the label os must be text.");
  }

  @Test
  void failsOnASelectThatNamesAnUndeclaredLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {cpu: avx}, value: a}]}
        """)).hasMessage(files.at(14, 33) + "artifacts.java.url.select names the label cpu, which labels does not declare.");
  }

  @Test
  void failsOnASelectThatNamesAnUndeclaredValue(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: linux, arch: riscv}, value: a}]}
        """)).hasMessage(
        files.at(14, 45) + "artifacts.java.url.select names riscv for the label arch, which takes only x64, arm64.");
  }

  @Test
  void failsOnASelectThatNamesAnEnvironmentThatIsNotDeclared(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {env: staging}, value: a}]}
        """)).hasMessage(
        files.at(14, 33) + "artifacts.java.url.select names staging for the label env, which takes only dev, production.");
  }

  @Test
  void readsASelectThatNamesOnlyDeclaredLabelsAndValues(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java:
            url: {select: [{when: {os: [linux, windows], env: dev}, value: a}]}
        """);

    Select<?> url = (Select<?>) project.getResources()
        .get(new ResourceAddress("artifacts.java"))
        .getAnnotation(Download.class)
        .url();
    assertThat(url.getEntries().getFirst().when().labels()).isEqualTo(Map.of("os", Set.of("linux", "windows"), "env",
        Set.of("dev")));
  }

  @Test
  void failsAtTheLineOfAnUndeclaredValueInASelectWrittenAsABlock(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url:
              select:
                - when:
                    os: linux
                    arch: riscv
                  value: a
        """)).hasMessage(files.at(18, 19)
        + "artifacts.java.url.select names riscv for the label arch, which takes only x64, arm64.");
  }

  @Test
  void failsOnASelectInAnEnvironmentVariableThatNamesAnUndeclaredLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        workloads:
          web:
            env:
              A: {select: [{when: {cpu: avx}, value: a}]}
        """)).hasMessage(files.at(15, 33)
        + "workloads.web.env.A.select names the label cpu, which labels does not declare.");
  }
}
