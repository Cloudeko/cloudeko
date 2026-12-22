package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import io.vertx.core.file.FileSystemException;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ValuesFileTest {

  private Map<String, Value<?>> values(Project project) {
    return project.getEnvironments().get("production").values();
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void readsTheValuesOfAnEnvironmentWithTheirLocations(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.readWithValues(files.getHeader() + """
        variables:
          units: {type: string}
          memory: {type: string}
        """, """
        units: metric
        memory: {select: [{when: {os: linux}, value: 512m}, {default: 1g}]}
        """);

    assertThat(values(project).keySet()).containsExactly("units", "memory");
    assertThat(valueOf(values(project).get("units"))).isEqualTo("metric");
    assertThat(values(project).get("units").getLocation()).isEqualTo(new Location(files.getValuesFile(), 1, 8));
    assertThat(values(project).get("memory")).isInstanceOf(Select.class);
    assertThat(project.getEnvironments().get("dev").values()).isEmpty();
  }

  @Test
  void keepsTheTextOfValuesAsTheyWereWritten(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.readWithValues(files.getHeader() + """
        variables:
          strip: {type: string}
          enabled: {type: string}
          ratio: {type: string}
          quoted: {type: string}
          version: {type: string}
        """, "strip: 1\nenabled: false\nratio: 0.5\nquoted: \"2\"\nversion: 1.0.0\n");

    assertThat(values(project).values()).extracting(this::valueOf).containsExactly("1", "false", "0.5", "2", "1.0.0");
  }

  @Test
  void readsAValueThatReferencesASecret(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.readWithValues(files.getHeader() + """
        variables:
          password: {type: string}
        secrets:
          password: {}
        """, "password: ${secrets.password.value}\n");

    assertThat(values(project).get("password")).isInstanceOfSatisfying(Text.class, text -> assertThat(text
        .getParts()).containsExactly(new AttributeReference<>(new ResourceAddress("secrets.password"), "value",
            ValueType.TEXT)));
  }

  @Test
  void readsAnEmptyMappingOfValues(ProjectFiles files) throws IOException, TimeoutException {
    assertThat(values(files.read(files.getHeader()))).isEmpty();
  }

  @Test
  void failsOnAValueOfAnUndeclaredVariable(ProjectFiles files) {
    assertThat(files.readFailureWithValues(files.getHeader(), "units: metric\n")).hasMessage(files.getValuesFile()
        + ":1:8: the variable units is not declared in variables.");
  }

  @Test
  void failsOnAValueThatReferencesSelf(ProjectFiles files) {
    assertThat(files.readFailureWithValues(files.getHeader() + "variables:\n  units: {type: string}\n",
        "units: ${self.data}\n")).hasMessage(files.getValuesFile()
            + ":1:8: ${self.data}: self is only in the keys of a resource.");
  }

  @Test
  void failsOnAValueThatSelectsAnUndeclaredValue(ProjectFiles files) {
    assertThat(files.readFailureWithValues(files.getHeader() + "variables:\n  units: {type: string}\n",
        "units: {select: [{when: {os: macos}, value: metric}]}\n")).hasMessage(files.getValuesFile()
            + ":1:30: var.units.select names macos for the label os, which takes only linux, windows.");
  }

  @Test
  void failsOnValuesThatAreNotAMapping(ProjectFiles files) {
    assertThat(files.readFailureWithValues(files.getHeader(), "- metric\n")).hasMessage(files.getValuesFile()
        + ":1:1: production.vars.yaml must be a mapping.");
  }

  @Test
  void failsOnAnEmptyValuesFile(ProjectFiles files) {
    assertThat(files.readFailureWithValues(files.getHeader(), "")).hasMessage(files.getValuesFile()
        + ":1:1: production.vars.yaml is empty.");
  }

  @Test
  void failsAsTheFileSystemDoesOnAMissingValuesFile(ProjectFiles files) throws IOException {
    Files.delete(Path.of(files.getValuesFile()));

    assertThat(catchThrowable(() -> files.read(files.getHeader()))).isInstanceOf(FileSystemException.class);
  }
}
