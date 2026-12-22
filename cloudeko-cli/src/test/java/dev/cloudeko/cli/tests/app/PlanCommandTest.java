package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.junit5.VertxExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class PlanCommandTest {

  @Test
  void printsEveryResourceItWouldCreateWithItsKeys(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");

    int exitCode = console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).startsWith("Planning dev...\n").contains("  + secrets.token\n",
        "  + artifacts.app\n      path: app\n", "  + workloads.web\n      run: always\n",
        "  + workloads.client\n      run: once\n").endsWith("Plan for dev: 4 to create\n");
    assertThat(console.error()).isEmpty();
  }

  @Test
  void printsTheChangesInTheOrderTheyApply(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");

    console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(console.output().lines().filter(line -> line.startsWith("  + "))).containsSubsequence(
        "  + artifacts.app", "  + workloads.web", "  + workloads.client");
  }

  @Test
  void showsAValueThatOnlyAnApplyKnows(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "hello").setToken(console, services, "dev");

    console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(console.output()).contains("  + workloads.web\n", "      env: (known after apply)\n");
  }

  @Test
  void neverPrintsTheValueOfASecret(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");

    console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(console.output()).contains("\"TOKEN\":\"(sensitive)\"").doesNotContain(TestProject.TOKEN);
  }

  @Test
  void appliesNothing(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").setToken(console, services, "dev");
    console.cloudeko(project, services, "plan", "--env", "dev");

    int exitCode = console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("Plan for dev: 4 to create\n").doesNotContain("Applying ", "  ok ", "Applied ");
  }

  @Test
  void printsNoChangesAfterAnApply(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web").apply(console, services);

    int exitCode = console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Planning dev...\nNo changes.\n");
  }

  @Test
  void namesTheArtifactWhoseContentCausesAReplaceWithItsOldAndNewDigest(Console console, ProjectFolder project,
      ServiceDeployment services) {
    new TestProject(project, "web").apply(console, services);
    project.edit("app/Server.java", "listening on", "serving on");

    console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(console.output()).contains("  ~ artifacts.app\n", "  -/+ workloads.web (artifacts.app)\n")
        .containsPattern("\n      artifacts\\.app: sha256:(\\w{64}) -> sha256:(?!\\1)\\w{64}\n")
        .doesNotContain("      command: ");
  }

  @Test
  void printsTheWorkloadsThatRestartWithWhatTheyDependOn(Console console, ProjectFolder project,
      ServiceDeployment services) {
    new TestProject(project, "hello").apply(console, services);
    project.edit("cloudeko.yaml", "echo migrated >", "echo migrated again >");

    console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(console.output()).isEqualTo("""
        Planning dev...
          -/+ workloads.migrate (command)
              command: ["/bin/sh","-c","echo migrated > migrated.txt"] -> ["/bin/sh","-c","echo migrated again > migrated.txt"]
          r workloads.web (depends on workloads.migrate)
        Plan for dev: 1 to replace, 1 to restart
        """);
  }

  @Test
  void failsWithoutASecretItNeeds(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "plan", "--env", "dev");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error().lines()).singleElement().asString().startsWith("failed: ").contains("token");
    assertThat(console.output()).isEqualTo("Planning dev...\n");
  }

  @Test
  void failsOnAnEnvironmentItDoesNotHave(Console console, ProjectFolder project, ServiceDeployment services) {
    new TestProject(project, "web");

    int exitCode = console.cloudeko(project, services, "plan", "--env", "staging");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).contains("staging");
  }
}
