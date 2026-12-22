package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.orchestrator.tests.ProjectFiles;
import dev.cloudeko.plan.Target;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class SelectTest {

  private Project java(ProjectFiles files, String url) throws IOException, TimeoutException {
    return files.read(files.getHeader() + "artifacts:\n  java:\n    url:\n" + url.indent(6));
  }

  private Object url(ProjectFiles files, Project project, Target target) {
    return new ProjectEvaluator(project).resolveToJson(project.getResources()
        .get(new ResourceAddress("artifacts.java"))
        .getAnnotation(Download.class)
        .url(), "artifacts.java.url", target);
  }

  @Test
  void choosesTheEntryThatMatchesTheTarget(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {os: windows}
            value: windows.zip
        """);

    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev")))
        .isEqualTo("linux.tar.gz");
    assertThat(url(files, java, new Target().addLabel("os", "windows").addLabel("arch", "x64").addLabel("env", "dev")))
        .isEqualTo("windows.zip");
  }

  @Test
  void choosesTheDefaultWhenNoEntryMatches(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - default: other.zip
        """);

    assertThat(url(files, java, new Target().addLabel("os", "windows").addLabel("arch", "arm64").addLabel("env", "dev")))
        .isEqualTo("other.zip");
  }

  @Test
  void prefersAMatchingEntryToTheDefault(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - default: other.zip
          - when: {arch: [x64, arm64]}
            value: any.tar.gz
        """);

    assertThat(url(files, java, new Target().addLabel("os", "windows").addLabel("arch", "arm64").addLabel("env", "dev")))
        .isEqualTo("any.tar.gz");
  }

  @Test
  void failsWhenNoEntryMatchesAndThereIsNoDefault(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
        """);

    assertThat(catchThrowable(
        () -> url(files, java, new Target().addLabel("os", "windows").addLabel("arch", "x64").addLabel("env", "production"))))
        .isInstanceOf(
            ProjectException.class)
        .hasMessage(
            files.at(15, 7) + "artifacts.java.url has no entry for the target {os=windows, "
                + "arch=x64, env=production}, and no default.");
  }

  @Test
  void choosesTheMostSpecificEntry(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {os: linux, arch: arm64}
            value: linux-arm64.tar.gz
          - when: {os: linux, arch: arm64, env: dev}
            value: linux-arm64-dev.tar.gz
        """);

    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev")))
        .isEqualTo("linux.tar.gz");
    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "arm64").addLabel("env", "production")))
        .isEqualTo("linux-arm64.tar.gz");
    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "arm64").addLabel("env", "dev")))
        .isEqualTo("linux-arm64-dev.tar.gz");
  }

  @Test
  void failsWhenTwoEntriesMatchAndNeitherIsMoreSpecific(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {arch: x64}
            value: x64.tar.gz
          - default: other.zip
        """);

    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "arm64").addLabel("env", "dev")))
        .isEqualTo("linux.tar.gz");
    assertThat(catchThrowable(
        () -> url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev"))))
        .isInstanceOf(ProjectException.class)
        .hasMessage(files.at(15, 7) + "artifacts.java.url has two entries for the target {os=linux, arch=x64, env=dev}, "
            + "at lines 16 and 18, and neither is more specific.");
  }

  @Test
  void failsWhenTwoEntriesNameTheSameLabels(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: [linux, windows]}
            value: any.tar.gz
          - when: {os: linux}
            value: linux.tar.gz
        """);

    assertThat(catchThrowable(
        () -> url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev"))))
        .hasMessageEndingWith(
            "at lines 16 and 18, and neither is more specific.");
  }

  @Test
  void failsWhenTheMostSpecificEntriesTie(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {os: linux}
            value: linux.tar.gz
          - when: {os: linux, arch: x64}
            value: linux-x64.tar.gz
          - when: {os: linux, env: dev}
            value: linux-dev.tar.gz
        """);

    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "production")))
        .isEqualTo("linux-x64.tar.gz");
    assertThat(catchThrowable(
        () -> url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev"))))
        .hasMessageEndingWith(
            "at lines 18 and 20, and neither is more specific.");
  }

  @Test
  void choosesByEnvironment(ProjectFiles files) throws IOException, TimeoutException {
    Project java = java(files, """
        select:
          - when: {env: dev}
            value: debug.tar.gz
          - when: {env: production}
            value: release.tar.gz
        """);

    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "dev")))
        .isEqualTo("debug.tar.gz");
    assertThat(url(files, java, new Target().addLabel("os", "linux").addLabel("arch", "x64").addLabel("env", "production")))
        .isEqualTo("release.tar.gz");
  }
}
