package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.WaitFor;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class WaitForTest {

  private String web(String waitFor) {
    return """
        artifacts:
          app: {path: app}
        workloads:
          migrate: {run: once}
          web:
            wait_for: %s
        """.formatted(waitFor);
  }

  @Test
  void waitsForEachWorkloadInTheOrderTheyAreWritten(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + web("[workloads.migrate, workloads.cache]") + """
          cache: {run: always}
        """);

    assertThat(project.getResources().get(new ResourceAddress("workloads.web")).getAnnotations(WaitFor.class))
        .containsExactly(new WaitFor(new ResourceAddress("workloads.migrate")), new WaitFor(new ResourceAddress(
            "workloads.cache")));
  }

  @Test
  void waitsForNothingOnAnEmptyList(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + web("[]"));

    assertThat(project.getResources().get(new ResourceAddress("workloads.web")).getAnnotations(WaitFor.class))
        .isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = { "artifacts.app", "workloads.missing", "workloads", "workloads.", "migrate",
      "workloads.migrate.data", "${workloads.migrate.data}" })
  void failsOnAnEntryThatNamesNoWorkload(String entry, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("[\"" + entry + "\"]"))).hasMessage(files.at(17, 17)
        + "workloads.web.wait_for names " + entry + ", which is not a workload of the project.");
  }

  @Test
  void failsOnAWaitForThatIsNoList(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("workloads.migrate"))).hasMessage(files.at(17, 15)
        + "workloads.web.wait_for must be a list.");
  }

  @Test
  void failsOnAnEntryThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("[{workload: migrate}]"))).hasMessage(files.at(17, 16)
        + "an entry of workloads.web.wait_for must be text.");
  }

  @Test
  void failsOnAWorkloadThatWaitsForItself(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("[workloads.web]"))).hasMessage(files.at(17, 16)
        + "workloads.web.wait_for names workloads.web, which is the workload itself.");
  }

  @Test
  void failsAtTheEntryThatNamesTheWorkloadItselfAfterAnother(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + web("[workloads.migrate, workloads.web]"))).hasMessage(files
        .at(17, 35) + "workloads.web.wait_for names workloads.web, which is the workload itself.");
  }

  @Test
  void readsAWaitForOfAWorkloadWithTheSameNameInAnotherSection(ProjectFiles files) throws IOException,
      TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          app: {path: app}
        workloads:
          app: {run: once}
          web:
            wait_for: [workloads.app]
        """);

    assertThat(project.getResources().get(new ResourceAddress("workloads.web")).getAnnotations(WaitFor.class))
        .containsExactly(new WaitFor(new ResourceAddress("workloads.app")));
  }

  @Test
  void failsOnAWaitForOfABuild(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        builds:
          jar:
            dir: weather
            command: [mvn, package]
            outputs: [target/weather.jar]
            wait_for: [builds.jar]
        """)).hasMessage(files.at(17, 15) + "builds.jar has an unknown key wait_for.");
  }
}
