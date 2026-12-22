package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Command;
import dev.cloudeko.model.annotation.EnvironmentVariable;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueType;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ReferenceTypeTest {

  @Test
  void keepsTheTypeOfAValueThatIsOnlyOneReference(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        workloads:
          db: {run: once}
        artifacts:
          app: {path: app, strip: "${workloads.db.exit}"}
        """);

    assertThat(project.getResources().get(new ResourceAddress("artifacts.app")).getAnnotation(Strip.class).levels())
        .isEqualTo(new AttributeReference<>(new ResourceAddress("workloads.db"), "exit", ValueType.INTEGER));
  }

  @Test
  void readsAnIntegerReferenceInsideTextAsText(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        workloads:
          db: {run: always}
          web: {env: {DB_PID: "pid ${workloads.db.pid}"}}
        """);

    assertThat(project.getResources()
        .get(new ResourceAddress("workloads.web"))
        .getAnnotation(EnvironmentVariable.class)
        .value()).isInstanceOfSatisfying(Text.class, text -> {
          assertThat(text.getParts().getFirst()).isInstanceOfSatisfying(Literal.class, literal -> assertThat(literal
              .getValue()).isEqualTo("pid "));
          assertThat(text.getParts().getLast()).isEqualTo(new AttributeReference<>(new ResourceAddress(
              "workloads.db"), "pid", ValueType.INTEGER));
        });
  }

  @Test
  void readsAReferenceInAnItemOfAList(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader() + """
        artifacts:
          java: {path: jdk}
        workloads:
          web: {command: ["${artifacts.java.dir}/bin/java", -jar, app.jar]}
        """);

    ValueList<?> command = (ValueList<?>) project.getResources()
        .get(new ResourceAddress("workloads.web"))
        .getAnnotation(Command.class)
        .arguments();
    assertThat(command.getItems().getFirst()).isInstanceOfSatisfying(Text.class, text -> assertThat(text)
        .hasToString("${artifacts.java.dir}/bin/java"));
  }

  @Test
  void failsOnATextReferenceForAnIntegerKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          app: {path: app, strip: "${artifacts.app.dir}"}
        """)).hasMessage(files.at(13, 28) + "artifacts.app.strip must be an integer, and ${artifacts.app.dir} is "
        + "text.");
  }

  @Test
  void failsOnAnIntegerReferenceForATextKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        workloads:
          db: {run: always}
          web: {env: {DB_PID: "${workloads.db.pid}"}}
        """)).hasMessage(files.at(14, 24) + "workloads.web.env.DB_PID must be text, and ${workloads.db.pid} is an "
        + "integer.");
  }

  @Test
  void failsOnTextForAnIntegerKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          app: {path: app, strip: "${artifacts.app.dir}1"}
        """)).hasMessage(files.at(13, 28) + "artifacts.app.strip must be an integer, and ${artifacts.app.dir}1 is "
        + "text.");
  }

  @Test
  void failsOnAReferenceForAListKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        variables:
          tool: {type: string}
        builds:
          jar: {command: "${var.tool}"}
        """)).hasMessage(files.at(15, 19) + "builds.jar.command must be a list of text, and ${var.tool} is text.");
  }

  @Test
  void failsOnTextForAListKey(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        variables:
          tool: {type: string}
        builds:
          jar: {command: "${var.tool} package"}
        """)).hasMessage(files.at(15, 19) + "builds.jar.command must be a list of text, and ${var.tool} package is "
        + "text.");
  }
}
