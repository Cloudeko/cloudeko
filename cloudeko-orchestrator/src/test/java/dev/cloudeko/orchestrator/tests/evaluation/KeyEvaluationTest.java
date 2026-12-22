package dev.cloudeko.orchestrator.tests.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.VariableDefinition;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.resource.Secret;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluation;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class KeyEvaluationTest {

  private final Target target = new Target().addLabel("os", "linux").addLabel("env", "dev");
  private final Workload parent = new Workload("parent").setRun("always");
  private final Secret password = new Secret("password");
  private final VariableDefinition database = new VariableDefinition("database", null, null);
  private final Map<ResourceAddress, JsonObject> attributes = Map.of(
      parent.getAddress(), new JsonObject().put("pid", 41).put("data", "/data/parent"),
      password.getAddress(), new JsonObject().put("value", "hunter2"));

  private KeyEvaluation evaluate(Project project, String address, Map<String, Value<?>> values) {
    return new ProjectEvaluator(project).keys(target, values).evaluate(project.getResources().get(
        new ResourceAddress(address)), attributes);
  }

  private Project project() {
    return new Project().addTarget(Map.of("os", "linux")).add(parent).add(password).addVariable(database);
  }

  @Test
  void keepsTheTypeOfAValueThatIsOnlyAReference() {
    Artifact java = new Artifact("java").setPath("jdk").setStrip(parent.getPid());

    KeyEvaluation evaluation = evaluate(project().add(java), "artifacts.java", Map.of());

    assertThat(((JsonObject) evaluation.keys()).getValue("strip")).isEqualTo(41);
    assertThat(evaluation.shown().getValue("strip")).isEqualTo(41);
  }

  @Test
  void makesTextOfAReferenceWithTextAroundIt() {
    Workload child = new Workload("child").setRun("once").setCommand(new ValueList<String>().add("run").add(new Text(
        "--parent=%s", parent.getPid())));

    KeyEvaluation evaluation = evaluate(project().add(child), "workloads.child", Map.of());

    assertThat(((JsonObject) evaluation.keys()).getJsonArray("command")).containsExactly("run", "--parent=41");
  }

  @Test
  void showsAReferenceToASensitiveAttributeAsSensitive() {
    Workload child = new Workload("child").setRun("once").setCommand(List.of("run")).setEnv("PASSWORD",
        password.getValue());

    KeyEvaluation evaluation = evaluate(project().add(child), "workloads.child", Map.of());

    assertThat(((JsonObject) evaluation.keys()).getJsonObject("env").getString("PASSWORD")).isEqualTo("hunter2");
    assertThat(evaluation.shown().getJsonObject("env").getString("PASSWORD")).isEqualTo(Section.SENSITIVE);
  }

  @Test
  void showsTextWithASensitivePartAsSensitive() {
    Workload child = new Workload("child").setRun("once").setCommand(List.of("run")).setEnv("DATABASE",
        new Text("postgres://admin:%s@localhost/weather", password.getValue()));

    KeyEvaluation evaluation = evaluate(project().add(child), "workloads.child", Map.of());

    assertThat(((JsonObject) evaluation.keys()).getJsonObject("env").getString("DATABASE")).isEqualTo(
        "postgres://admin:hunter2@localhost/weather");
    assertThat(evaluation.shown().getJsonObject("env").getString("DATABASE")).isEqualTo(Section.SENSITIVE);
    assertThat(evaluation.shown().encode()).doesNotContain("hunter2");
  }

  @Test
  void showsTextThatReadsASensitiveAttributeThroughAVariableAsSensitive() {
    Workload child = new Workload("child").setRun("once").setCommand(new ValueList<String>().add("run").add(new Text(
        "--database=%s", database.getReference())));

    KeyEvaluation evaluation = evaluate(project().add(child), "workloads.child", Map.of("database", new Text(
        "admin:%s", password.getValue())));

    assertThat(((JsonObject) evaluation.keys()).getJsonArray("command")).containsExactly("run",
        "--database=admin:hunter2");
    assertThat(evaluation.shown().getJsonArray("command").getString(1)).isEqualTo(Section.SENSITIVE);
  }

  @Test
  void showsTextWithoutASensitivePartAsItIs() {
    Workload child = new Workload("child").setRun("once").setCommand(new ValueList<String>().add("run").add(new Text(
        "--data=%s", parent.getData())));

    KeyEvaluation evaluation = evaluate(project().add(child), "workloads.child", Map.of());

    assertThat(evaluation.shown().getJsonArray("command").getString(1)).isEqualTo("--data=/data/parent");
  }

  @Test
  void leavesAKeyUnknownWhileAnAttributeItReadsIsUnknown() {
    Workload other = new Workload("other").setRun("always");
    Workload child = new Workload("child").setRun("once").setCommand(new ValueList<String>().add("run").add(new Text(
        "--data=%s", other.getData())));

    KeyEvaluation evaluation = evaluate(project().add(other).add(child), "workloads.child", Map.of());

    assertThat(evaluation.unknownKeys()).containsExactly("command");
    assertThat(evaluation.shown().getString("command")).isEqualTo("(known after apply)");
  }

  @Test
  void digestsNoKeyWithoutADigestKey() {
    Workload child = new Workload("child").setRun("once").setCommand(List.of("run"));

    KeyEvaluation evaluation = new ProjectEvaluator(project().add(child)).keys(target, (SecretKey) null).evaluate(
        child, attributes);

    assertThat(evaluation.digests()).isEmpty();
  }
}
