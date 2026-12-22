package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.When;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(VertxExtension.class)
class WhenTest {

  private String web(String when) {
    return "workloads:\n  web:\n    run: always\n    when: " + when + "\n";
  }

  private Resource resource(Project project, String address) {
    return project.getResources().get(new ResourceAddress(address));
  }

  @Test
  void readsTheLabelsAndValuesItMatches(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = resource(files.read(files.getHeader() + web("{os: [linux, windows], env: dev}")), "workloads.web");

    assertThat(web.getWhen().labels()).isEqualTo(Map.of("os", Set.of("linux", "windows"), "env", Set.of("dev")));
    assertThat(web.getWhen().location()).isEqualTo(new Location(files.getFile(), 15, 11));
    assertThat(web.getAnnotation(When.class).selector()).isEqualTo(web.getWhen());
  }

  @Test
  void leavesAResourceWithoutWhenForEveryTarget(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = resource(files.read(files.getHeader() + "workloads:\n  web: {run: always}\n"), "workloads.web");

    assertThat(web.getWhen()).isNull();
    assertThat(web.getAnnotation(When.class)).isNull();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      artifacts | ', path: web' | 1
      builds    | ''            | 0
      secrets   | ''            | 0
      workloads | ''            | 0
      """)
  void readsWhenOnEveryResource(String section, String keys, int annotations, ProjectFiles files)
      throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + section + ":\n  web: {when: {env: production}" + keys + "}\n");

    assertThat(resource(project, section + ".web").getWhen().labels()).isEqualTo(Map.of("env", Set.of(
        "production")));
    assertThat(resource(project, section + ".web").getAnnotations()).hasSize(1 + annotations);
  }

  @Test
  void failsOnAnUndeclaredLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{cpu: avx}"))).hasMessage(files.at(15, 17)
        + "workloads.web.when names the label cpu, which labels does not declare.");
  }

  @Test
  void failsOnAnUndeclaredValue(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{arch: riscv}"))).hasMessage(files.at(15, 18)
        + "workloads.web.when names riscv for the label arch, which takes only x64, arm64.");
  }

  @Test
  void failsOnAnEnvironmentThatIsNotDeclared(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{env: staging}"))).hasMessage(files.at(15, 17)
        + "workloads.web.when names staging for the label env, which takes only dev, production.");
  }

  @Test
  void failsOnAWhenThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("dev"))).hasMessage(files.at(15, 11)
        + "workloads.web.when must be a mapping.");
  }

  @Test
  void failsOnAWhenThatSelects(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{select: [{default: {env: dev}}]}"))).hasMessage(files.at(
        15, 11) + "workloads.web.when must be a mapping.");
  }

  @Test
  void failsOnAWhenThatNamesNoLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{}"))).hasMessage(files.at(15, 11)
        + "a selector names no label.");
  }

  @Test
  void failsOnALabelWithNoValueToMatch(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{os: []}"))).hasMessage(files.at(15, 16)
        + "the label os has no value to match.");
  }

  @Test
  void failsOnALabelValueThatIsNotText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{os: [[linux]]}"))).hasMessage(files.at(15, 17)
        + "a value of the label os must be text.");
  }

  @Test
  void failsAtTheLineOfAnUndeclaredLabelInAWhenWrittenAsABlock(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        workloads:
          web:
            run: always
            when:
              os: linux
              cpu: avx
        """)).hasMessage(files.at(17, 12) + "workloads.web.when names the label cpu, which labels does not declare.");
  }

  @Test
  void failsOnAnUndeclaredValueInAListOfValues(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("{os: [linux, macos]}"))).hasMessage(files.at(15, 24)
        + "workloads.web.when names macos for the label os, which takes only linux, windows.");
  }
}
