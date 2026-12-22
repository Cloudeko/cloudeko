package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Build;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(VertxExtension.class)
class ResourceTest {

  @Test
  void readsEachSectionIntoItsTypedResources(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java: {path: jdk}
        builds:
          jar: {dir: weather}
        secrets:
          token: {}
        workloads:
          web: {run: always}
          worker: {run: once}
        """);

    assertThat(project.getResources().keySet()).extracting(Object::toString).containsExactly("artifacts.java",
        "builds.jar", "secrets.token", "workloads.web", "workloads.worker");
    assertThat(project.getResources().get(new ResourceAddress("artifacts.java"))).isInstanceOf(Artifact.class);
    assertThat(project.getResources().get(new ResourceAddress("builds.jar"))).isInstanceOf(Build.class);
    assertThat(project.getResources().get(new ResourceAddress("secrets.token"))).isInstanceOf(Secret.class);
    assertThat(project.getResources().get(new ResourceAddress("workloads.web"))).isInstanceOf(Workload.class);
  }

  @Test
  void keepsTheAddressAndLocationOfAResource(ProjectFiles files) throws IOException, TimeoutException {
    Resource web = files.read(files.getHeader() + "workloads:\n  web:\n    run: always\n").getResources().get(
        new ResourceAddress("workloads.web"));

    assertThat(web.getSection()).isEqualTo("workloads");
    assertThat(web.getName()).isEqualTo("web");
    assertThat(web.getAddress()).hasToString("workloads.web");
    assertThat(web.getLocation()).isEqualTo(new Location(files.getFile(), 14, 5));
  }

  @Test
  void readsAnEmptySection(ProjectFiles files) throws IOException, TimeoutException {
    assertThat(files.read(files.getHeader() + "workloads: {}\n").getResources()).isEmpty();
  }

  @Test
  void keepsNamesWithDashesAndUnderscores(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "artifacts:\n  cloudeko-state_2: {path: state}\n");

    assertThat(project.getResources().keySet()).containsExactly(new ResourceAddress("artifacts", "cloudeko-state_2"));
  }

  @Test
  void keepsTwoResourcesOfOneNameInTwoSections(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "artifacts:\n  weather: {path: app}\nworkloads:\n  weather: {}\n");

    assertThat(project.getResources().keySet()).containsExactly(new ResourceAddress("artifacts.weather"),
        new ResourceAddress("workloads.weather"));
  }

  @Test
  void failsOnAResourceThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: jdk\n")).hasMessage(files.at(13, 9)
        + "artifacts.java must be a mapping.");
  }

  @Test
  void failsOnASectionThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts: [java]\n")).hasMessage(files.at(12, 12)
        + "artifacts must be a mapping.");
  }

  @Test
  void failsOnAResourceThatIsNotAName(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java.home: {path: jdk}\n")).hasMessage(files.at(
        13, 14) + "java.home is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      artifacts | {path: app, mode: fast}           | 26
      artifacts | {path: app, files: [a]}           | 27
      builds    | {dir: app, image: jdk}            | 26
      builds    | {dir: app, watch: [src]}          | 26
      builds    | {dir: app, output: a.jar}         | 27
      secrets   | {description: a, value: b}        | 32
      workloads | {run: once, restart: always}      | 29
      workloads | {run: once, ports: [http]}        | 27
      workloads | {run: once, compatible_with: {}}  | 37
      """)
  void failsOnAKeyItsTypeDoesNotHave(String section, String keys, int column, ProjectFiles files) {
    String key = keys.substring(keys.lastIndexOf(", ") + 2, keys.lastIndexOf(':'));

    assertThat(files.readFailure(files.getHeader() + section + ":\n  web: " + keys + "\n")).hasMessage(files.at(13,
        column) + section + ".web has an unknown key " + key + ".");
  }
}
