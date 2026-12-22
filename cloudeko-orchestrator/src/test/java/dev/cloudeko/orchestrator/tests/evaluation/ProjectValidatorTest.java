package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.evaluation.ProjectValidator;
import dev.cloudeko.orchestrator.tests.ProjectFiles;
import dev.cloudeko.plan.Target;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ProjectValidatorTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private static final String CONFIG = """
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
          when: {env: dev}
          command: [debug, "${workloads.web.data}"]
          run: once
      """;

  private Target target(String os, String environment) {
    return new Target().addLabel("os", os).addLabel("arch", "x64").addLabel("env", environment);
  }

  private Throwable validateFailure(ProjectFiles files, String values) {
    return catchThrowable(() -> new ProjectEvaluator(files.readWithValues(files.getHeader() + CONFIG, values))
        .getValidator()
        .validate(target("linux", "production"))
        .await(TIMEOUT));
  }

  private Throwable validateFailure(ProjectValidator validator, Target target) {
    return catchThrowable(() -> validator.validate(target).await(TIMEOUT));
  }

  private ProjectValidator validator(ProjectFiles files, String config) throws IOException, TimeoutException {
    return new ProjectEvaluator(files.read(files.getHeader() + config)).getValidator();
  }

  @Test
  void passesForEveryTargetAndEnvironment(ProjectFiles files) throws IOException, TimeoutException {
    files.values("dev", "url: sqlite:a.db\n");
    ProjectValidator validator = new ProjectEvaluator(files.readWithValues(files.getHeader() + CONFIG,
        "url: sqlite:a.db\n")).getValidator();

    for (String environment : List.of("dev", "production")) {
      validator.validate(target("linux", environment)).await(TIMEOUT);
      validator.validate(target("windows", environment)).await(TIMEOUT);
    }
  }

  @Test
  void passesWithAValueThatReferencesASecret(ProjectFiles files) {
    assertThat(validateFailure(files, "url: ${secrets.password.value}\nunits: metric\n")).isNull();
  }

  @Test
  void failsOnAVariableWithoutDefaultOrValue(ProjectFiles files) {
    assertThat(validateFailure(files, "units: metric\n")).isInstanceOf(ProjectException.class)
        .hasMessage(files.at(14, 8) + "the variable url has no default, and no value for the environment "
            + "production.");
  }

  @Test
  void failsOnAValueOfAnUndeclaredVariable(ProjectFiles files) {
    assertThat(validateFailure(files, "url: a\nunit: metric\n")).hasMessage(files.valuesAt(2, 7)
        + "the variable unit is not declared in variables.");
  }

  @Test
  void failsOnAValueThatSelectsAnUndeclaredValue(ProjectFiles files) {
    assertThat(validateFailure(files, "url: {select: [{when: {env: staging}, value: a}]}\n"))
        .hasMessage(files.valuesAt(1, 29) + "var.url.select names staging for the label env, which takes only dev, "
            + "production.");
  }

  @Test
  void resolvesTheSelectOfAValue(ProjectFiles files) {
    assertThat(validateFailure(files, "url: {select: [{when: {env: production}, value: a}]}\n")).isNull();
    assertThat(validateFailure(files, "url: {select: [{when: {env: dev}, value: a}]}\n"))
        .hasMessage(files.valuesAt(1, 6) + "var.url has no entry for the target {os=linux, arch=x64, "
            + "env=production}, and no default.");
  }

  @Test
  void failsOnAValueThatIsNotText(ProjectFiles files) {
    assertThat(validateFailure(files, "url: [a, b]\n")).hasMessage(files.valuesAt(1, 6) + "var.url must be text.");
  }

  @Test
  void failsOnAValueThatIsOneReferenceOfAnotherType(ProjectFiles files) {
    assertThat(validateFailure(files, "url: ${workloads.web.pid}\n")).hasMessage(files.valuesAt(1, 6)
        + "var.url must be text, and ${workloads.web.pid} is an integer.");
  }

  @Test
  void putsAnIntegerIntoTheTextOfAValue(ProjectFiles files) {
    assertThat(validateFailure(files, "url: \"pid ${workloads.web.pid}\"\n")).isNull();
  }

  @Test
  void failsOnAValueThatReferencesAMissingResource(ProjectFiles files) {
    assertThat(validateFailure(files, "url: ${secrets.pasword.value}\n")).hasMessage(files.valuesAt(1, 6)
        + "${secrets.pasword.value}: secrets.pasword does not exist.");
  }

  @Test
  void failsOnSelfInAValue(ProjectFiles files) {
    assertThat(validateFailure(files, "url: ${self.data}\n")).hasMessage(files.valuesAt(1, 6)
        + "${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnAValueThatReferencesAResourceThatDoesNotExistForTheTarget(ProjectFiles files) {
    assertThat(validateFailure(files, "url: ${workloads.debugger.data}\n")).hasMessage(files.valuesAt(1, 6)
        + "workloads.debugger.data refers to workloads.debugger, which does not exist for the target {os=linux, "
        + "arch=x64, env=production}.");
  }

  @Test
  void failsOnADefaultThatReferencesAResourceThatDoesNotExistForTheTarget(ProjectFiles files)
      throws IOException, TimeoutException {
    ProjectValidator validator = validator(files, CONFIG.replace("url: {type: string}",
        "url: {type: string, default: \"${workloads.debugger.data}\"}"));

    validator.validate(target("linux", "dev")).await(TIMEOUT);
    assertThat(validateFailure(validator, target("linux", "production"))).hasMessage(files.at(14, 33)
        + "workloads.debugger.data refers to workloads.debugger, which does not exist for the target {os=linux, "
        + "arch=x64, env=production}.");
  }

  @Test
  void failsOnADefaultWithSelf(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + CONFIG.replace("url: {type: string}",
        "url: {type: string, default: \"${self.data}\"}"))).hasMessage(files.at(14, 33)
            + "${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnAKeyThatReferencesAResourceThatDoesNotExistForTheTarget(ProjectFiles files)
      throws IOException, TimeoutException {
    files.values("dev", "url: a\n");
    ProjectValidator validator = new ProjectEvaluator(files.readWithValues(files.getHeader() + CONFIG
        + "  proxy:\n    command: [\"${workloads.debugger.data}\"]\n    run: once\n", "url: a\n")).getValidator();

    validator.validate(target("linux", "dev")).await(TIMEOUT);
    assertThat(validateFailure(validator, target("windows", "production"))).hasMessage(files.at(26, 16)
        + "workloads.debugger.data refers to workloads.debugger, which does not exist for the target {os=windows, "
        + "arch=x64, env=production}.");
  }

  @Test
  void failsOnAKeyWithoutAnEntryForTheTarget(ProjectFiles files) throws IOException, TimeoutException {
    ProjectValidator validator = new ProjectEvaluator(files.readWithValues(files.getHeader() + CONFIG.replace(
        "command: [run, ", "command: [{select: [{when: {os: linux}, value: run}]}, "), "url: a\n")).getValidator();

    validator.validate(target("linux", "production")).await(TIMEOUT);
    assertThat(validateFailure(validator, target("windows", "production"))).hasMessage(files.at(19, 15)
        + "workloads.web.command[0] has no entry for the target {os=windows, arch=x64, env=production}, and no "
        + "default.");
  }

  @Test
  void failsOnAResourceOfASectionThatNoProviderOwns() {
    Project project = project(new Resource(new ResourceAddress("extras", "thing")));

    assertThat(validateFailure(new ProjectEvaluator(project).getValidator(), target("linux", "dev")))
        .isInstanceOf(ProjectException.class)
        .hasMessage("no provider owns the section extras.");
  }

  @Test
  void returnsAFailedFutureRatherThanThrowing() {
    Project project = project(new Resource(new ResourceAddress("extras", "thing")));

    assertThat(new ProjectEvaluator(project).getValidator().validate(target("linux", "dev")).failed()).isTrue();
  }

  @Test
  void failsOnATargetWithoutAnEnvironmentOfTheProject() {
    Project project = project(new Resource(new ResourceAddress("extras", "thing")));

    assertThat(validateFailure(new ProjectEvaluator(project).getValidator(), target("linux", "staging")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The target {os=linux, arch=x64, env=staging} names no environment of the project.");
  }

  private Project project(Resource resource) {
    return new Project()
        .setName("test")
        .setVersion("1.0.0")
        .addLabel("os", List.of("linux", "windows"))
        .addLabel("arch", List.of("x64"))
        .addTarget(Map.of("os", "linux", "arch", "x64"))
        .addEnvironment(new EnvironmentDefinition("dev", EnvironmentMode.LIVE, Map.of()))
        .add(resource);
  }
}
