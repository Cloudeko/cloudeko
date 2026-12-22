package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.VariableDefinition;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.Text;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class VariableTest {

  @Test
  void readsVariablesWithTheirDefaultsAndDescriptions(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        variables:
          units: {type: string, default: imperial, description: The units of the forecasts}
          url: {type: string}
        """);

    VariableDefinition units = project.getVariables().get("units");
    assertThat(project.getVariables().keySet()).containsExactly("units", "url");
    assertThat(units.description()).isEqualTo("The units of the forecasts");
    assertThat(units.location()).isEqualTo(new Location(files.getFile(), 13, 10));
    assertThat(units.defaultValue()).isInstanceOfSatisfying(Literal.class, literal -> {
      assertThat(literal.getValue()).isEqualTo("imperial");
      assertThat(literal.getLocation()).isEqualTo(new Location(files.getFile(), 13, 34));
    });
    assertThat(project.getVariables().get("url")).isEqualTo(new VariableDefinition("url", null, null, new Location(
        files.getFile(), 14, 8)));
  }

  @Test
  void keepsADefaultAsItWasWritten(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "variables:\n  port: {type: string, default: 8080}\n");

    assertThat(project.getVariables().get("port").defaultValue()).isInstanceOfSatisfying(Literal.class,
        literal -> assertThat(literal.getValue()).isEqualTo("8080"));
  }

  @Test
  void readsADefaultThatSelects(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        variables:
          units: {type: string, default: {select: [{when: {env: dev}, value: metric}, {default: imperial}]}}
        """);

    assertThat(project.getVariables().get("units").defaultValue()).isInstanceOf(Select.class);
  }

  @Test
  void readsADefaultThatReferencesTheTarget(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + "variables:\n  profile: {type: string, default: \"${target.env}\"}\n");

    assertThat(project.getVariables().get("profile").defaultValue()).isInstanceOfSatisfying(Text.class,
        text -> assertThat(text.getParts()).containsExactly(new TargetReference("env")));
  }

  @Test
  void failsOnAVariableWithoutType(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  units: {default: metric}\n")).hasMessage(files.at(
        13, 10) + "variables.units has no type.");
  }

  @Test
  void failsOnAVariableOfAnotherType(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  port: {type: integer}\n")).hasMessage(files.at(13,
        16) + "variables.port.type is integer, and must be string.");
  }

  @Test
  void failsOnAVariableWithAnUnknownKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  units: {type: string, required: true}\n"))
        .hasMessage(files.at(13, 35) + "variables.units has an unknown key required.");
  }

  @Test
  void failsOnAVariableThatIsNotAMapping(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  units: string\n")).hasMessage(files.at(13, 10)
        + "variables.units must be a mapping.");
  }

  @Test
  void failsOnADescriptionThatIsNotText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  units: {type: string, description: [a]}\n"))
        .hasMessage(files.at(13, 38) + "variables.units.description must be text.");
  }

  @Test
  void failsOnAVariableThatIsNotAName(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  9lives: {type: string}\n")).hasMessage(files.at(
        13, 11) + "9lives is not a name: a name starts with a letter, and holds only letters, digits, - and _.");
  }

  @Test
  void failsOnADefaultThatSelectsAnUndeclaredValue(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        variables:
          units: {type: string, default: {select: [{when: {env: staging}, value: metric}]}}
        """)).hasMessage(
        files.at(13, 57) + "variables.units.default.select names staging for the label env, which takes only dev, production.");
  }

  @Test
  void failsOnADefaultThatReferencesAnUndeclaredVariable(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "variables:\n  units: {type: string, default: \"${var.size}\"}\n"))
        .hasMessage(files.at(13, 35) + "${var.size}: the variable size is not declared in variables.");
  }
}
