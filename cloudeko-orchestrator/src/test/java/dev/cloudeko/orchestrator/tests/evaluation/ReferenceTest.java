package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.orchestrator.evaluation.ProjectValidator;
import dev.cloudeko.orchestrator.tests.ProjectFiles;
import dev.cloudeko.plan.Target;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class ReferenceTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final String ONE_REFERENCE = " is not one reference: a ${...} holds var.<NAME>, target.<LABEL>, "
      + "self.<ATTRIBUTE> or <SECTION>.<NAME>.<ATTRIBUTE>, and no operator or function.";

  private final Target target = new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev");

  private ProjectValidator validator(ProjectFiles files, String config) throws IOException, TimeoutException {
    return new ProjectEvaluator(files.read(files.getHeader() + config)).getValidator();
  }

  private ProjectValidator javaWith(ProjectFiles files, String keys) throws IOException, TimeoutException {
    return validator(files, """
        workloads:
          web:
            command: [run]
            run: once
        artifacts:
          java:
        """ + keys);
  }

  private Throwable validateFailure(ProjectValidator validator) {
    return catchThrowable(() -> validator.validate(target).await(TIMEOUT));
  }

  @Test
  void passesAReferenceOfTheTypeOfItsKey(ProjectFiles files) throws IOException, TimeoutException {
    ProjectValidator validator = javaWith(files, "    path: ${target.os}\n    strip: ${workloads.web.pid}\n");

    validator.validate(target).await(TIMEOUT);
    validator.validate(new Target().addLabel("os", "windows").addLabel("arch", "x64").addLabel("env", "production"))
        .await(TIMEOUT);
  }

  @Test
  void failsOnAReferenceOfAnotherTypeThanItsKey(ProjectFiles files) throws IOException, TimeoutException {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java:\n    path: jdk\n    strip: ${target.os}\n"))
        .hasMessage(files.at(15, 12) + "artifacts.java.strip must be an integer, and ${target.os} is text.");
  }

  @Test
  void makesTextOfAReferenceWithAnythingAroundIt(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    command: [run]\n    run: once\n"
        + "artifacts:\n  java:\n    path: jdk\n    strip: \"1${workloads.web.pid}\"\n")).hasMessage(files.at(19, 13)
            + "artifacts.java.strip must be an integer, and 1${workloads.web.pid} is text.");
  }

  @Test
  void putsAnIntegerIntoText(ProjectFiles files) throws IOException, TimeoutException {
    validator(files, """
        workloads:
          web:
            command: [run, "--parent=${workloads.parent.pid}"]
            run: once
          parent:
            command: [run]
            run: always
            ready: {tcp: "localhost:8080"}
        """).validate(target).await(TIMEOUT);
  }

  @ParameterizedTest
  @ValueSource(strings = { "${1 + 2}", "${dyn(1)}", "${target.os + 'x'}", "${workloads.web.pid > 0}" })
  void failsOnAnythingButOneReferenceInsideTheBraces(String value, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web:\n    command: [run, \"" + value
        + "\"]\n    run: once\n")).hasMessage(files.at(14, 21) + value + ONE_REFERENCE);
  }

  @Test
  void failsOnTwoReferencesInsideTheBraces(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader()
        + "workloads:\n  web:\n    command: [run, \"${target.os target.arch}\"]\n    run: once\n"))
        .hasMessageEndingWith("${target.os target.arch}" + ONE_REFERENCE);
  }

  @Test
  void failsOnAKeyThatReadsAnAttributeTheResourceDoesNotHave(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader()
        + "workloads:\n  web:\n    command: [run, \"${workloads.web.url}\"]\n    run: once\n"))
        .hasMessage(files.at(14, 21) + "${workloads.web.url}: workloads has no attribute url.");
  }

  @Test
  void failsOnAKeyThatReadsAResourceThatDoesNotExist(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader()
        + "workloads:\n  web:\n    command: [run, \"${workloads.webb.pid}\"]\n    run: once\n"))
        .hasMessage(files.at(14, 21) + "${workloads.webb.pid}: workloads.webb does not exist.");
  }

  @Test
  void failsOnAKeyThatReadsAnUndeclaredVariable(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader()
        + "workloads:\n  web:\n    command: [run, \"${var.units}\"]\n    run: once\n"))
        .hasMessage(files.at(14, 21) + "${var.units}: the variable units is not declared in variables.");
  }

  @Test
  void failsOnAKeyThatReadsAnUndeclaredLabel(ProjectFiles files) throws IOException, TimeoutException {
    assertThat(validateFailure(validator(files,
        "workloads:\n  web:\n    command: [run, \"${target.region}\"]\n    run: once\n")))
        .isInstanceOf(ProjectException.class)
        .hasMessage(files.at(14, 21) + "${target.region}: the label region is not declared in labels.");
  }

  @Test
  void readsTheEnvironmentAsALabel(ProjectFiles files) throws IOException, TimeoutException {
    validator(files, "workloads:\n  web:\n    command: [run, \"${target.env}\"]\n    run: once\n").validate(target)
        .await(TIMEOUT);
  }

  @Test
  void failsOnSelfThatReadsAnAttributeItsResourceDoesNotHave(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader()
        + "workloads:\n  web:\n    command: [run, \"${self.url}\"]\n    run: once\n"))
        .hasMessage(files.at(14, 21) + "${self.url}: workloads has no attribute url.");
  }

  @Test
  void checksTheValueOfAReferenceThatIsKnown(ProjectFiles files) throws IOException, TimeoutException {
    ProjectValidator validator = validator(files, "workloads:\n  web:\n    run: ${target.os}\n    command: [run]\n");

    assertThat(validateFailure(validator)).hasMessage(files.at(14, 10) + "workloads.web.run must be always or once.");
  }

  @Test
  void passesAKeyThatIsUnknownUntilAnApply(ProjectFiles files) throws IOException, TimeoutException {
    validator(files, """
        workloads:
          web:
            run: once
            command: [run]
          proxy:
            run: once
            command: [proxy, "${workloads.web.data}"]
        """).validate(target).await(TIMEOUT);
  }

  @Test
  void checksEveryRuleOfAValueWithoutAReference(ProjectFiles files) throws IOException, TimeoutException {
    assertThat(validateFailure(validator(files, "workloads:\n  web:\n    run: sometimes\n    command: [run]\n")))
        .hasMessage(files.at(14, 10) + "workloads.web.run must be always or once.");
  }
}
