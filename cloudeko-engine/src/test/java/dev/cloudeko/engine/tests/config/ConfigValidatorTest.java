package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ConfigValidator;
import dev.cloudeko.engine.config.internal.Node;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class ConfigValidatorTest extends ConfigTest {

  private static final String CONFIG = HEADER + """
      variables:
        units: {type: string, default: imperial}
        url: {type: string}
      secrets:
        password: {description: a password}
      workloads:
        web:
          command: [run, "--units=${var.units}", "--url=${var.url}"]
          run: once
        debugger:
          compatible_with: {env: [dev]}
          command: [debug, "${workloads.web.url}"]
          run: once
      """;

  private ConfigValidator validator(String content) throws IOException, TimeoutException {
    return validator(read(content));
  }

  private Throwable validateFailure(String values) throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG);
    Map<String, Node> read = readValues(values);
    return catchThrowable(() -> validator.validate(target("linux", "x64", "production"), read).await(TIMEOUT));
  }

  private String valuesAt(int line, int column) {
    return valuesFile + ":" + line + ":" + column + ": ";
  }

  @Test
  void passesForEveryTargetAndEnvironment() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG);
    Map<String, Node> values = readValues("url: sqlite:a.db\n");

    for (String environment : new String[] { "dev", "production" }) {
      validator.validate(target("linux", "x64", environment), values).await(TIMEOUT);
      validator.validate(target("windows", "x64", environment), values).await(TIMEOUT);
    }
  }

  @Test
  void passesWithAValueThatReferencesASecret() throws IOException, TimeoutException {
    assertThat(validateFailure("url: ${secrets.password.value}\nunits: metric\n")).isNull();
  }

  @Test
  void failsOnAVariableWithoutDefaultOrValue() throws IOException, TimeoutException {
    assertThat(validateFailure("units: metric\n")).isInstanceOf(ConfigException.class).hasMessage(at(14, 8)
        + "the variable url has no default, and no value for the environment production.");
  }

  @Test
  void failsOnAValueOfAnUndeclaredVariable() throws IOException, TimeoutException {
    assertThat(validateFailure("url: a\nunit: metric\n")).hasMessage(valuesAt(2, 7)
        + "the variable unit is not declared in variables.");
  }

  @Test
  void failsOnAValueThatSelectsAnUndeclaredValue() throws IOException, TimeoutException {
    assertThat(validateFailure("url: {select: [{when: {env: staging}, value: a}]}\n")).hasMessage(valuesAt(1, 23)
        + "the label env has no value staging, only dev, production.");
  }

  @Test
  void resolvesTheSelectOfAValue() throws IOException, TimeoutException {
    assertThat(validateFailure("url: {select: [{when: {env: production}, value: a}]}\n")).isNull();
    assertThat(validateFailure("url: {select: [{when: {env: dev}, value: a}]}\n")).hasMessage(valuesAt(1, 6)
        + "var.url has no entry for the target {os=linux, arch=x64, env=production}, and no default.");
  }

  @Test
  void failsOnAValueThatIsNotText() throws IOException, TimeoutException {
    assertThat(validateFailure("url: [a, b]\n")).hasMessage(valuesAt(1, 6) + "var.url must be text.");
  }

  @Test
  void failsOnAValueThatIsOneExpressionOfAnotherType() throws IOException, TimeoutException {
    assertThat(validateFailure("url: ${workloads.web.ports}\n")).hasMessage(valuesAt(1, 6)
        + "var.url is a string, and ${workloads.web.ports} is not.");
  }

  @Test
  void putsAnExpressionOfAnotherTypeIntoTheTextOfAValue() throws IOException, TimeoutException {
    assertThat(validateFailure("url: \"pid ${workloads.web.pid}\"\n")).isNull();
  }

  @Test
  void failsOnAValueThatReferencesAMissingResource() throws IOException, TimeoutException {
    assertThat(validateFailure("url: ${secrets.pasword.value}\n")).hasMessage(valuesAt(1, 6)
        + "${secrets.pasword.value}: secrets.pasword does not exist.");
  }

  @Test
  void failsOnSelfInAValue() throws IOException, TimeoutException {
    assertThat(validateFailure("url: ${self.data}\n")).hasMessage(valuesAt(1, 6)
        + "${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnAValueThatReferencesAResourceThatDoesNotExistForTheTarget() throws IOException, TimeoutException {
    assertThat(validateFailure("url: ${workloads.debugger.url}\n")).hasMessage(valuesAt(1, 6) + "workloads.debugger"
        + ".url refers to workloads.debugger, which does not exist for the target {os=linux, arch=x64, "
        + "env=production}.");
  }

  @Test
  void failsOnADefaultThatReferencesAResourceThatDoesNotExistForTheTarget() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG.replace("url: {type: string}",
        "url: {type: string, default: \"${workloads.debugger.url}\"}"));

    validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT);
    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "production"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(14, 32) + "workloads.debugger.url refers to workloads.debugger, which does not exist for the "
            + "target {os=linux, arch=x64, env=production}.");
  }

  @Test
  void failsOnADefaultWithSelf() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG.replace("url: {type: string}",
        "url: {type: string, default: \"${self.data}\"}"));

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(14,
            32) + "${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnAKeyThatReferencesAResourceThatDoesNotExistForTheTarget() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG + "  proxy:\n    command: [\"${workloads.debugger.url}\"]\n    run: once\n");

    Map<String, Node> values = readValues("url: a\n");

    validator.validate(target("linux", "x64", "dev"), values).await(TIMEOUT);
    assertThat(catchThrowable(() -> validator.validate(target("windows", "x64", "production"), values).await(TIMEOUT)))
        .hasMessage(
            at(26, 15) + "workloads.debugger.url refers to workloads.debugger, which does not exist for the target "
                + "{os=windows, arch=x64, env=production}.");
  }

  @Test
  void compilesTheKeysOfAResourceOnlyForTheTargetsItExistsFor() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG.replace("command: [debug, \"${workloads.web.url}\"]",
        "command: [debug, \"${workloads.web.urll}\"]"));
    Map<String, Node> values = readValues("url: a\n");

    validator.validate(target("linux", "x64", "production"), values).await(TIMEOUT);
    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), values).await(TIMEOUT)))
        .hasMessage(at(23, 22)
            + "${workloads.web.urll}: workloads has no attribute urll.");
  }

  @Test
  void failsOnAKeyWithoutAnEntryForTheTarget() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG.replace("command: [run, ",
        "command: [{select: [{when: {os: linux}, value: run}]}, "));
    Map<String, Node> values = readValues("url: a\n");

    validator.validate(target("linux", "x64", "production"), values).await(TIMEOUT);
    assertThat(catchThrowable(() -> validator.validate(target("windows", "x64", "production"), values).await(TIMEOUT)))
        .hasMessage(
            at(19, 15) + "workloads.web.command[0] has no entry for the target {os=windows, arch=x64, env=production}, "
                + "and no default.");
  }

  @Test
  void failsOnAKeyThatDoesNotCompile() throws IOException, TimeoutException {
    ConfigValidator validator = validator(CONFIG.replace("${var.units}", "${var.unit}"));

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(19,
            20) + "${var.unit}: the variable unit is not declared in variables.");
  }

  @Test
  void failsOnAKeyThatTheSchemaOfItsSectionDoesNotDeclare() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + "workloads:\n  web:\n    run: once\n    command: [run]\n    colour: red\n");

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .isInstanceOf(ConfigException.class)
        .hasMessage(at(16, 13) + "workloads.web.colour: Property \"colour\" does not match additional properties schema.");
  }

  @Test
  void failsOnAKeyOfAnotherTypeThanItsSchema() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + "artifacts:\n  java: {path: jdk, strip: one}\n");

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(13, 28) + "artifacts.java.strip: Instance type string is invalid. Expected integer.");
  }

  @Test
  void failsOnAnItemOfAListOfAnotherType() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + "workloads:\n  web: {run: once, command: [run, 1]}\n");

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(13, 35) + "workloads.web.command[1]: Instance type number is invalid. Expected string.");
  }

  @Test
  void failsOnARequiredKeyThatIsMissing() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + "files:\n  routes: {name: a.yaml}\n");

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(13, 11) + "files.routes: Instance does not have required property \"content\".");
  }

  @Test
  void checksTheKeysOfEachTargetAfterTheirSelect() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + """
        artifacts:
          java:
            strip: {select: [{when: {os: windows}, value: one}, {default: 1}]}
            path: jdk
        """);

    validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT);
    assertThat(catchThrowable(() -> validator.validate(target("windows", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(14, 51) + "artifacts.java.strip: Instance type string is invalid. Expected integer.");
  }

  @Test
  void failsOnASectionWithoutASchema() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + "extras:\n  thing: {a: b}\n");

    assertThat(catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT)))
        .hasMessage(at(13, 10) + "the section extras is not one the engine knows.");
  }

  @Test
  void returnsAFailedFutureRatherThanThrowing() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + "extras:\n  thing: {a: b}\n");

    assertThat(validator.validate(target("linux", "x64", "dev"), Map.of()).failed()).isTrue();
  }

  private ConfigValidator javaWith(String keys) throws IOException, TimeoutException {
    return validator(HEADER + """
        workloads:
          web:
            command: [run]
            run: once
        artifacts:
          java:
        """ + keys);
  }

  private Throwable validateFailure(ConfigValidator validator) {
    return catchThrowable(() -> validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT));
  }

  @Test
  void passesAnExpressionOfTheTypeOfItsKey() throws IOException, TimeoutException {
    ConfigValidator validator = javaWith("    path: ${target.os}\n    strip: ${workloads.web.pid}\n");

    validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT);
    validator.validate(target("windows", "x64", "production"), Map.of()).await(TIMEOUT);
  }

  @Test
  void passesAnExpressionOfTypeIntThatHasNoReference() throws IOException, TimeoutException {
    javaWith("    path: jdk\n    strip: ${1 + 2}\n").validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT);
  }

  @Test
  void failsOnAnExpressionOfAnotherTypeThanItsKey() throws IOException, TimeoutException {
    assertThat(validateFailure(javaWith("    strip: ${target.os}\n"))).isInstanceOf(ConfigException.class)
        .hasMessage(at(18, 12) + "artifacts.java.strip: ${target.os}: Instance type string is invalid. Expected "
            + "integer.");
  }

  @Test
  void failsOnAnExpressionOfTypeMapWhereItsKeyTakesText() throws IOException, TimeoutException {
    assertThat(validateFailure(javaWith("    path: ${workloads.web.ports}\n"))).hasMessage(at(18, 11)
        + "artifacts.java.path: ${workloads.web.ports}: Instance type object is invalid. Expected string.");
  }

  @Test
  void failsOnAnExpressionOfAnItemOfAnotherType() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + """
        workloads:
          web:
            command: [run, "${workloads.web.pid}"]
            run: once
        """);

    assertThat(validateFailure(validator)).hasMessage(at(14, 20)
        + "workloads.web.command[1]: ${workloads.web.pid}: Instance type number is invalid. Expected string.");
  }

  @Test
  void failsOnAnExpressionOfTypeDyn() throws IOException, TimeoutException {
    assertThat(validateFailure(javaWith("    strip: ${dyn(1)}\n"))).hasMessage(at(18, 12)
        + "${dyn(1)}: a value of type dyn cannot be checked against the schema of its key.");
  }

  @Test
  void checksTextWithAnExpressionAsText() throws IOException, TimeoutException {
    javaWith("    path: jdk-${target.os}\n").validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT);
    assertThat(validateFailure(javaWith("    strip: 1${workloads.web.pid}\n"))).hasMessage(at(18, 12)
        + "artifacts.java.strip: 1${workloads.web.pid}: Instance type string is invalid. Expected integer.");
  }

  @Test
  void checksOnlyTheTypeOfAnExpression() throws IOException, TimeoutException {
    ConfigValidator validator = validator(HEADER + """
        workloads:
          web:
            run: ${target.os}
            command: [run]
        """);

    validator.validate(target("linux", "x64", "dev"), Map.of()).await(TIMEOUT);
    assertThat(validateFailure(validator(HEADER + "workloads:\n  web:\n    run: once\n    command: [run]\n    stop: ${target"
        + ".os}\n    colour: ${target.os}\n"))).hasMessage(at(17, 13) + "workloads.web.colour: ${target.os}: "
            + "Property \"colour\" does not match additional properties schema.");
  }

  @Test
  void checksEveryRuleOfAValueWithoutAnExpression() throws IOException, TimeoutException {
    assertThat(validateFailure(validator(HEADER + "workloads:\n  web:\n    run: sometimes\n"))).hasMessageStartingWith(
        at(14, 10) + "workloads.web.run: ");
  }
}
