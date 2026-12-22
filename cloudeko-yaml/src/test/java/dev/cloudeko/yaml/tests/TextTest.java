package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.model.value.VariableReference;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class TextTest {

  private Value<String> env(Project project) {
    return project.getResources()
        .get(new ResourceAddress("workloads.web"))
        .getAnnotation(EnvironmentVariable.class)
        .value();
  }

  private String workload(String environmentValue) {
    return """
        artifacts:
          app: {path: app}
        variables:
          units: {type: string}
        workloads:
          web:
            env: {VALUE: "%s"}
        """.formatted(environmentValue);
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void readsOneReferenceAsATextThatKeepsItsLocation(ProjectFiles files) throws IOException, TimeoutException {
    Text text = (Text) env(files.read(files.getHeader() + workload("${artifacts.app.dir}")));

    assertThat(text.getParts()).containsExactly(new AttributeReference<>(new ResourceAddress("artifacts.app"), "dir",
        ValueType.TEXT));
    assertThat(text.getLocation()).isEqualTo(new Location(files.getFile(), 18, 19));
  }

  @Test
  void putsEachReferenceIntoTheTextAroundIt(ProjectFiles files) throws IOException, TimeoutException {
    Text text = (Text) env(files.read(files.getHeader() + workload("${var.units}-${target.os}/bin")));

    assertThat(text.getParts()).hasSize(4);
    assertThat(text.getParts().getFirst()).isEqualTo(new VariableReference("units"));
    assertThat(valueOf(text.getParts().get(1))).isEqualTo("-");
    assertThat(text.getParts().get(2)).isEqualTo(new TargetReference("os"));
    assertThat(valueOf(text.getParts().getLast())).isEqualTo("/bin");
    assertThat(text).hasToString("${var.units}-${target.os}/bin");
  }

  @Test
  void readsTwoReferencesSideBySide(ProjectFiles files) throws IOException, TimeoutException {
    Text text = (Text) env(files.read(files.getHeader() + workload("${var.units}${target.os}")));

    assertThat(text.getParts()).containsExactly(new VariableReference("units"), new TargetReference("os"));
  }

  @ParameterizedTest
  @ValueSource(strings = { "$var.units", "$ {var.units}", "{var.units}", "100$" })
  void readsTextWithoutAReferenceAsALiteral(String value, ProjectFiles files) throws IOException, TimeoutException {
    assertThat(valueOf(env(files.read(files.getHeader() + workload(value))))).isEqualTo(value);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "var.units == 'metric' ? 'C' : 'F'",
      "size(var.units)",
      "var.units + 'x'",
      "!var.units",
      "var.units[0]",
      "['mvn', 'package']",
      "artifacts.app",
      "artifacts.app.dir.name",
      "var",
      " var.units",
      "var.units ",
      "",
      "Var.units",
      "var.9units" })
  void failsOnAnythingButOneReference(String source, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${" + source + "}"))).hasMessage(files.at(18, 19) + "${"
        + source + "} is not one reference: a ${...} holds var.<NAME>, target.<LABEL>, self.<ATTRIBUTE> or "
        + "<SECTION>.<NAME>.<ATTRIBUTE>, and no operator or function.");
  }

  @Test
  void failsAtTheColumnOfTheReferenceThatIsWrong(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("a ${var.units} ${size(var.units)}"))).hasMessage(files
        .at(18, 34) + "${size(var.units)} is not one reference: a ${...} holds var.<NAME>, target.<LABEL>, "
        + "self.<ATTRIBUTE> or <SECTION>.<NAME>.<ATTRIBUTE>, and no operator or function.");
  }

  @Test
  void failsOnAReferenceInsideAReference(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${var.${var.units}}"))).hasMessageEndingWith(
        "${var.${var.units} is not one reference: a ${...} holds var.<NAME>, target.<LABEL>, self.<ATTRIBUTE> or "
            + "<SECTION>.<NAME>.<ATTRIBUTE>, and no operator or function.");
  }

  @Test
  void failsOnAReferenceWithoutItsClosingBrace(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + workload("${var.units"))).hasMessage(files.at(18, 19)
        + "${var.units has no closing }.");
  }

  @Test
  void failsAtTheTextOnAReferenceAfterALineBreak(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        variables:
          units: {type: string}
        workloads:
          web:
            env:
              VALUE: |
                first
                ${size(var.units)}
        """)).hasMessage(files.at(17, 14) + "${size(var.units)} is not one reference: a ${...} holds var.<NAME>, "
        + "target.<LABEL>, self.<ATTRIBUTE> or <SECTION>.<NAME>.<ATTRIBUTE>, and no operator or function.");
  }
}
