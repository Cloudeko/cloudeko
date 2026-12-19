package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.engine.EnvironmentMode;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.EnvironmentDefinition;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.config.internal.VariableDefinition;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigParserTest extends ConfigTest {

  @Test
  void readsTheEngineSections() throws IOException, TimeoutException {
    Config config = read(HEADER);

    assertThat(config.name()).isEqualTo("test");
    assertThat(config.version()).isEqualTo("1.0.0");
    assertThat(config.labels()).containsExactly(Map.entry("os", Set.of("linux", "windows")), Map.entry("arch", Set.of(
        "x64", "arm64")), Map.entry("env", Set.of("dev", "production")));
    assertThat(config.targets()).containsExactly(new Target().addLabel("os", "linux").addLabel("arch", "x64"),
        new Target().addLabel("os", "windows").addLabel("arch", "x64"));
    assertThat(config.environments().values()).containsExactly(new EnvironmentDefinition("dev", EnvironmentMode.LIVE,
        "dev.vars.yaml", new Location(file, 10, 8)),
        new EnvironmentDefinition("production", EnvironmentMode.IMMUTABLE,
            "production.vars.yaml", new Location(file, 11, 15)));
    assertThat(config.variables()).isEmpty();
    assertThat(config.resourcesByAddress()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = { "name", "version", "labels", "targets", "environments" })
  void failsWithoutASectionOfTheEngine(String section) {
    assertThat(readFailure(HEADER.replaceAll("(?m)^" + section + ":.*\n(  .*\n)*", "")))
        .hasMessageEndingWith(": cloudeko.yaml has no " + section + ".");
  }

  @Test
  void failsOnANameThatIsNotText() {
    assertThat(readFailure(HEADER.replace("name: test", "name: [test]"))).hasMessage(at(1, 7)
        + "name must be text.");
  }

  @Test
  void failsOnLabelsThatDeclareEnv() {
    assertThat(readFailure(HEADER.replace("arch: [x64, arm64]", "env: [dev]"))).hasMessage(at(5, 8)
        + "labels cannot declare env, whose values are the environments.");
  }

  @Test
  void failsOnALabelWithNoValues() {
    assertThat(readFailure(HEADER.replace("arch: [x64, arm64]", "arch: []"))).hasMessage(at(5, 9)
        + "labels.arch has no values.");
  }

  @Test
  void failsOnALabelValueListedTwice() {
    assertThat(readFailure(HEADER.replace("arch: [x64, arm64]", "arch: [x64, x64]"))).hasMessage(at(5, 15)
        + "labels.arch has x64 twice.");
  }

  @Test
  void failsOnALabelWhoseValuesAreNotAList() {
    assertThat(readFailure(HEADER.replace("arch: [x64, arm64]", "arch: x64"))).hasMessage(at(5, 9)
        + "labels.arch must be a list.");
  }

  @Test
  void failsOnALabelThatIsNotAName() {
    assertThat(readFailure(HEADER.replace("arch: [x64, arm64]", "cpu.arch: [x64]"))).hasMessage(at(5, 13)
        + "cpu.arch is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void failsOnNoEnvironment() {
    assertThat(readFailure(HEADER.replaceAll("(?s)environments:.*", "environments: {}\n"))).hasMessage(at(9, 15)
        + "environments declares no environment.");
  }

  @Test
  void failsOnAModeThatIsNeitherLiveNorImmutable() {
    assertThat(readFailure(HEADER.replace("mode: live", "mode: sometimes"))).hasMessage(at(10, 15)
        + "environments.dev.mode is sometimes, and must be live or immutable.");
  }

  @Test
  void failsOnAnEnvironmentWithoutMode() {
    assertThat(readFailure(HEADER.replace("{mode: live, values: dev.vars.yaml}", "{values: dev.vars.yaml}")))
        .hasMessage(at(10, 8) + "environments.dev has no mode.");
  }

  @Test
  void failsOnAnEnvironmentWithoutValues() {
    assertThat(readFailure(HEADER.replace("{mode: live, values: dev.vars.yaml}", "{mode: live}"))).hasMessage(at(10, 8)
        + "environments.dev has no values.");
  }

  @Test
  void failsOnAnEnvironmentWithAnUnknownKey() {
    assertThat(readFailure(HEADER.replace("values: dev.vars.yaml}", "values: dev.vars.yaml, port: 80}")))
        .hasMessage(at(10, 50) + "environments.dev has an unknown key port.");
  }

  @Test
  void failsOnAnEnvironmentThatIsNotAName() {
    assertThat(readFailure(HEADER.replace("  dev: {", "  dev env: {"))).hasMessage(at(10, 12)
        + "dev env is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void failsOnNoTarget() {
    assertThat(readFailure(HEADER.replaceAll("(?s)targets:.*environments:", "targets: []\nenvironments:")))
        .hasMessage(at(6, 10) + "targets lists no target.");
  }

  @Test
  void failsOnATargetWithoutAValueForALabel() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "{os: windows}"))).hasMessage(at(8, 5)
        + "the target {os=windows} has no value for the label arch.");
  }

  @Test
  void failsOnATargetWithAnUndeclaredLabel() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "{os: windows, arch: x64, cpu: avx}")))
        .hasMessage(at(8, 5) + "the label cpu is not declared in labels.");
  }

  @Test
  void failsOnATargetWithAnUndeclaredValue() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "{os: macos, arch: x64}"))).hasMessage(at(8, 5)
        + "the label os has no value macos, only linux, windows.");
  }

  @Test
  void failsOnATargetThatSetsEnv() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "{os: windows, arch: x64, env: dev}")))
        .hasMessage(at(8, 5) + "a target cannot set env, which each environment sets.");
  }

  @Test
  void failsOnATargetListedTwice() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "{arch: x64, os: linux}"))).hasMessage(at(8, 5)
        + "the target {arch=x64, os=linux} is listed twice.");
  }

  @Test
  void failsOnATargetWithAListOfValues() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "{os: windows, arch: [x64, arm64]}")))
        .hasMessage(at(8, 25) + "the label arch of a target must be text.");
  }

  @Test
  void failsOnATargetThatIsNotAMapping() {
    assertThat(readFailure(HEADER.replace("{os: windows, arch: x64}", "windows"))).hasMessage(at(8, 5)
        + "a target must be a mapping.");
  }

  @Test
  void readsVariablesWithTheirDefaultsAndDescriptions() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        variables:
          units: {type: string, default: imperial, description: The units of the forecasts}
          url: {type: string}
        """);

    assertThat(config.variables().values()).containsExactly(new VariableDefinition("units", "string", new Node.Scalar(
        "imperial", "imperial", new Location(file, 13, 34)), "The units of the forecasts", new Location(file, 13, 10)),
        new VariableDefinition("url", "string", null, null, new Location(file, 14, 8)));
  }

  @Test
  void failsOnAVariableWithoutType() {
    assertThat(readFailure(HEADER + "variables:\n  units: {default: metric}\n")).hasMessage(at(13, 10)
        + "variables.units has no type.");
  }

  @Test
  void failsOnAVariableOfAnotherType() {
    assertThat(readFailure(HEADER + "variables:\n  port: {type: integer}\n")).hasMessage(at(13, 16)
        + "variables.port.type is integer, and must be string.");
  }

  @Test
  void failsOnAVariableWithAnUnknownKey() {
    assertThat(readFailure(HEADER + "variables:\n  units: {type: string, required: true}\n")).hasMessage(at(13, 35)
        + "variables.units has an unknown key required.");
  }

  @Test
  void failsOnAVariableThatIsNotAName() {
    assertThat(readFailure(HEADER + "variables:\n  9lives: {type: string}\n")).hasMessage(at(13, 11)
        + "9lives is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void failsOnADefaultThatSelectsAnUndeclaredValue() {
    assertThat(readFailure(HEADER + """
        variables:
          units: {type: string, default: {select: [{when: {env: staging}, value: metric}]}}
        """)).hasMessage(at(13, 51) + "the label env has no value staging, only dev, production.");
  }

  @Test
  void readsEveryOtherSectionAsResources() throws IOException, TimeoutException {
    Config config = read(HEADER + """
        artifacts:
          java: {path: jdk}
        workloads:
          web:
            run: always
            compatible_with: {env: [dev]}
          worker: {run: once}
        """);

    assertThat(config.resourcesByAddress().keySet()).containsExactly("artifacts.java", "workloads.web",
        "workloads.worker");
    Resource web = config.resourcesByAddress().get("workloads.web");
    assertThat(web.section()).isEqualTo("workloads");
    assertThat(web.name()).isEqualTo("web");
    assertThat(web.address()).isEqualTo("workloads.web");
    assertThat(web.location()).isEqualTo(new Location(file, 16, 5));
    assertThat(web.keys().asMapping("keys").entries().keySet()).containsExactly("run");
    assertThat(web.compatibleWith().valuesByLabel()).isEqualTo(Map.of("env", Set.of("dev")));
    assertThat(config.resourcesByAddress().get("workloads.worker").compatibleWith()).isNull();
  }

  @Test
  void failsOnACompatibleWithAnUndeclaredLabel() {
    assertThat(readFailure(HEADER + "workloads:\n  web: {compatible_with: {cpu: avx}}\n")).hasMessage(at(13, 26)
        + "the label cpu is not declared in labels.");
  }

  @Test
  void failsOnACompatibleWithThatIsNotAMapping() {
    assertThat(readFailure(HEADER + "workloads:\n  web: {compatible_with: dev}\n")).hasMessage(at(13, 26)
        + "workloads.web.compatible_with must be a mapping.");
  }

  @Test
  void failsOnASelectorInAResourceThatNamesAnUndeclaredValue() {
    assertThat(readFailure(HEADER + """
        artifacts:
          java:
            url: {select: [{when: {os: linux, arch: riscv}, value: a}]}
        """)).hasMessage(at(14, 27) + "the label arch has no value riscv, only x64, arm64.");
  }

  @Test
  void failsOnAResourceThatIsNotAMapping() {
    assertThat(readFailure(HEADER + "artifacts:\n  java: jdk\n")).hasMessage(at(13, 9)
        + "artifacts.java must be a mapping.");
  }

  @Test
  void failsOnASectionThatIsNotAMapping() {
    assertThat(readFailure(HEADER + "artifacts: [java]\n")).hasMessage(at(12, 12) + "artifacts must be a mapping.");
  }

  @Test
  void failsOnAResourceThatIsNotAName() {
    assertThat(readFailure(HEADER + "artifacts:\n  java.home: {path: jdk}\n")).hasMessage(at(13, 14)
        + "java.home is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void keepsNamesWithDashesAndUnderscores() throws IOException, TimeoutException {
    Config config = read(HEADER + "artifacts:\n  cloudeko-state_2: {path: state}\n");

    assertThat(config.resourcesByAddress().keySet()).isEqualTo(Set.of("artifacts.cloudeko-state_2"));
    assertThat(config.targets()).isEqualTo(List.of(new Target().addLabel("arch", "x64").addLabel("os", "linux"),
        new Target().addLabel("os", "windows").addLabel("arch", "x64")));
  }
}
