package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.common.testing.ProjectFolder;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class ValidateCommandTest {

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
  }

  @Test
  void validatesAProjectWithoutAnyService(Console console, ProjectFolder project) {
    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("cloudeko.yaml is valid for every target and environment.\n");
    assertThat(console.error()).isEmpty();
  }

  @Test
  void failsOnAKeyOfTheWrongTypeWithItsFileLineAndColumn(Console console, ProjectFolder project) {
    int line = project.read("cloudeko.yaml").lines().toList().indexOf("    strip: 1") + 1;
    project.edit("cloudeko.yaml", "    strip: 1\n", "    strip: one\n");

    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(project.getFolder().resolve("cloudeko.yaml") + ":" + line
        + ":12: artifacts.java.strip must be an integer.\n");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsOnAReferenceToAVariableItDoesNotHave(Console console, ProjectFolder project) {
    project.edit("cloudeko.yaml", "-Xmx${var.memory}", "-Xmx${var.memroy}");

    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith(project.getFolder().resolve("cloudeko.yaml") + ":").contains("var.memroy");
    assertThat(console.output()).isEmpty();
  }

  @Test
  void failsOnAReferenceToAResourceItDoesNotHave(Console console, ProjectFolder project) {
    project.edit("cloudeko.yaml", "wait_for: [workloads.migrate-weather]", "wait_for: [workloads.migrate]");

    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith(project.getFolder().resolve("cloudeko.yaml") + ":").contains(
        "workloads.migrate");
  }

  @Test
  void failsOnAnUnknownKey(Console console, ProjectFolder project) {
    project.edit("cloudeko.yaml", "    strip: 1\n", "    strip: 1\n    mirror: true\n");

    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith(project.getFolder().resolve("cloudeko.yaml") + ":").contains("mirror");
  }

  @Test
  void failsOnAValuesFileThatIsMissing(Console console, ProjectFolder project) throws IOException {
    Files.delete(project.getFolder().resolve("staging.vars.yaml"));

    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("staging.vars.yaml");
  }

  @Test
  void failsWithoutCloudekoYaml(Console console, ProjectFolder project) throws IOException {
    Files.delete(project.getFolder().resolve("cloudeko.yaml"));

    int exitCode = console.cloudeko(project, "validate");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains(project.getFolder().resolve("cloudeko.yaml").toString());
  }
}
