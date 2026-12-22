package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class ProjectParserTest {

  @Test
  void readsTheOrchestratorSections(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader());

    assertThat(project.getName()).isEqualTo("test");
    assertThat(project.getVersion()).isEqualTo("1.0.0");
    assertThat(project.getLabels()).containsExactly(Map.entry("os", List.of("linux", "windows")), Map.entry("arch",
        List.of("x64", "arm64")));
    assertThat(project.getTargets()).containsExactly(Map.of("os", "linux", "arch", "x64"), Map.of("os", "windows",
        "arch", "x64"));
    assertThat(project.getEnvironments().values()).containsExactly(new EnvironmentDefinition("dev",
        EnvironmentMode.LIVE, Map.of(), new Location(files.getFile(), 10, 8)),
        new EnvironmentDefinition("production",
            EnvironmentMode.IMMUTABLE, Map.of(), new Location(files.getFile(), 11, 15)));
    assertThat(project.getFiles()).containsExactly("cloudeko.yaml", "dev.vars.yaml", "production.vars.yaml");
    assertThat(project.getVariables()).isEmpty();
    assertThat(project.getResources()).isEmpty();
    assertThat(project.getUpdates()).isNull();
    assertThat(project.getArtifactLock().getDigests()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = { "name", "version", "labels", "targets", "environments" })
  void failsWithoutASectionOfTheOrchestrator(String section, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replaceAll("(?m)^" + section + ":.*\n(  .*\n)*", "")))
        .hasMessageEndingWith(": cloudeko.yaml has no " + section + ".");
  }

  @ParameterizedTest
  @ValueSource(strings = { "services", "components", "files", "ports" })
  void failsOnAnUnknownSection(String section, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + section + ":\n  web: {}\n")).hasMessage(files.at(13, 3)
        + "cloudeko.yaml has an unknown key " + section + ".");
  }

  @Test
  void failsOnANameThatIsNotText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("name: test", "name: [test]"))).hasMessage(files.at(1, 7)
        + "name must be text.");
  }

  @Test
  void failsOnAVersionThatIsNotText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("version: 1.0.0", "version: {major: 1}"))).hasMessage(
        files.at(2, 10) + "version must be text.");
  }

  @Test
  void failsOnLabelsThatDeclareEnv(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("arch: [x64, arm64]", "env: [dev]"))).hasMessage(files.at(5,
        8) + "labels cannot declare env, whose values are the environments.");
  }

  @Test
  void failsOnALabelWithNoValues(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("arch: [x64, arm64]", "arch: []"))).hasMessage(files.at(5,
        9) + "labels.arch has no values.");
  }

  @Test
  void failsOnALabelValueListedTwice(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("arch: [x64, arm64]", "arch: [x64, x64]"))).hasMessage(
        files.at(5, 15) + "labels.arch has x64 twice.");
  }

  @Test
  void failsOnALabelWhoseValuesAreNotAList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("arch: [x64, arm64]", "arch: x64"))).hasMessage(files.at(5,
        9) + "labels.arch must be a list.");
  }

  @Test
  void failsOnALabelThatIsNotAName(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("arch: [x64, arm64]", "cpu.arch: [x64]"))).hasMessage(files
        .at(5, 13) + "cpu.arch is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void failsOnNoEnvironment(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replaceAll("(?s)environments:.*", "environments: {}\n")))
        .hasMessage(files.at(9, 15) + "environments declares no environment.");
  }

  @Test
  void failsOnAModeThatIsNeitherLiveNorImmutable(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("mode: live", "mode: sometimes"))).hasMessage(files.at(10,
        15) + "environments.dev.mode is sometimes, and must be live or immutable.");
  }

  @Test
  void failsOnAnEnvironmentWithoutMode(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{mode: live, values: dev.vars.yaml}",
        "{values: dev.vars.yaml}"))).hasMessage(files.at(10, 8) + "environments.dev has no mode.");
  }

  @Test
  void failsOnAnEnvironmentWithoutValues(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{mode: live, values: dev.vars.yaml}", "{mode: live}")))
        .hasMessage(files.at(10, 8) + "environments.dev has no values.");
  }

  @Test
  void failsOnAnEnvironmentWithAnUnknownKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("values: dev.vars.yaml}",
        "values: dev.vars.yaml, port: 80}"))).hasMessage(files.at(10, 50) + "environments.dev has an unknown key port.");
  }

  @Test
  void failsOnAnEnvironmentThatIsNotAName(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("  dev: {", "  dev env: {"))).hasMessage(files.at(10, 12)
        + "dev env is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void failsOnNoTarget(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replaceAll("(?s)targets:.*environments:",
        "targets: []\nenvironments:"))).hasMessage(files.at(6, 10) + "targets lists no target.");
  }

  @Test
  void failsOnATargetWithoutAValueForALabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}", "{os: windows}"))).hasMessage(
        files.at(8, 5) + "the target {os=windows} has no value for the label arch.");
  }

  @Test
  void failsOnATargetWithAnUndeclaredLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}",
        "{os: windows, arch: x64, cpu: avx}")))
        .hasMessage(files.at(8, 35) + "targets names the label cpu, which labels does not declare.");
  }

  @Test
  void failsOnATargetWithAnUndeclaredValue(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}", "{os: macos, arch: x64}")))
        .hasMessage(files.at(8, 10) + "targets names macos for the label os, which takes only linux, windows.");
  }

  @Test
  void failsOnATargetThatSetsEnv(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}",
        "{os: windows, arch: x64, env: dev}"))).hasMessage(files.at(8, 5)
            + "a target cannot set env, which each environment sets.");
  }

  @Test
  void failsOnATargetListedTwice(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}", "{arch: x64, os: linux}")))
        .hasMessage(files.at(8, 5) + "the target {arch=x64, os=linux} is listed twice.");
  }

  @Test
  void failsOnATargetWithAListOfValues(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}",
        "{os: windows, arch: [x64, arm64]}"))).hasMessage(files.at(8, 25) + "the label arch of a target must be text.");
  }

  @Test
  void failsOnATargetThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader().replace("{os: windows, arch: x64}", "windows"))).hasMessage(files.at(
        8, 5) + "a target must be a mapping.");
  }

  @Test
  void keepsTheTargetsInTheOrderTheyAreWritten(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader().replace("{os: linux, arch: x64}", "{arch: arm64, os: linux}"));

    assertThat(project.getTargets()).containsExactly(Map.of("arch", "arm64", "os", "linux"), Map.of("os", "windows",
        "arch", "x64"));
  }
}
