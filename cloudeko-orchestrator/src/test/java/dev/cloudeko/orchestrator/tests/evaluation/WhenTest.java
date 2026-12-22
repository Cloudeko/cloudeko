package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.tests.ProjectFiles;
import dev.cloudeko.plan.Target;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WhenTest {

  private Resource web(ProjectFiles files, String when) throws IOException, TimeoutException {
    return files.read(files.getHeader() + "workloads:\n  web: {run: once, command: [run]" + when + "}\n")
        .getResources().get(new ResourceAddress("workloads.web"));
  }

  private boolean isCompatible(ProjectFiles files, Resource resource, String os, String environment)
      throws IOException, TimeoutException {
    Project project = files.read(files.getHeader());
    return new ProjectEvaluator(project).resolver(new Target().addLabel("os", os).addLabel("arch", "x64").addLabel(
        "env", environment)).isCompatible(resource);
  }

  @Test
  void isCompatibleWithEveryTargetWithoutWhen(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = web(files, "");

    assertThat(isCompatible(files, web, "windows", "production")).isTrue();
    assertThat(isCompatible(files, web, "linux", "dev")).isTrue();
  }

  @Test
  void isCompatibleOnlyWithTheTargetsItsWhenMatches(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = web(files, ", when: {os: linux, env: dev}");

    assertThat(isCompatible(files, web, "linux", "dev")).isTrue();
    assertThat(isCompatible(files, web, "linux", "production")).isFalse();
    assertThat(isCompatible(files, web, "windows", "dev")).isFalse();
  }

  @Test
  void matchesAnyOfTheValuesItListsForALabel(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = web(files, ", when: {os: [linux, windows], env: production}");

    assertThat(isCompatible(files, web, "linux", "production")).isTrue();
    assertThat(isCompatible(files, web, "windows", "production")).isTrue();
    assertThat(isCompatible(files, web, "windows", "dev")).isFalse();
  }

  @Test
  void failsOnAWhenThatNamesAValueTheLabelDoesNotHave(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web: {run: once, command: [run], when: {env: "
        + "staging}}\n"))
        .hasMessageEndingWith(":13:48: workloads.web.when names staging for the label env, which takes only dev, "
            + "production.");
  }

  @Test
  void failsOnAWhenThatNamesAnUndeclaredLabel(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "workloads:\n  web: {run: once, command: [run], when: {region: "
        + "eu}}\n")).hasMessageEndingWith(":13:51: workloads.web.when names the label region, which labels does not "
            + "declare.");
  }
}
