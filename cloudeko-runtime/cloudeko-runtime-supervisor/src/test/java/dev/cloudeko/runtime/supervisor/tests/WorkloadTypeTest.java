package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.VariableReference;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorkloadTypeTest {

  private final WorkloadType type = new WorkloadType();

  private Workload createServer() {
    return new Workload("web").setRun("always")
        .setCommand(List.of("/bin/server"))
        .setReady(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8080/ready")));
  }

  private Workload createTask() {
    return new Workload("migrate").setRun("once").setCommand(List.of("/bin/migrate"));
  }

  private Throwable catchFailure(Workload workload) {
    return catchThrowable(() -> type.specify(workload, new FakeKeyReader()));
  }

  @Test
  void ownsTheSectionWorkloadsWithNothingSensitive() {
    assertThat(type.getSection()).isEqualTo("workloads");
    assertThat(type.getResourceClass()).isEqualTo(Workload.class);
    assertThat(type.getSensitive()).isEmpty();
  }

  @Test
  void specifiesEveryKeyInTheOrderItReadsThem() {
    FakeKeyReader reader = new FakeKeyReader();

    WorkloadSpecification specification = type.specify(createServer().setDir("api")
        .setPath(List.of("/opt/tools/bin", "bin"))
        .setEnv("GREETING", "hi")
        .setEnv("LANG", "C")
        .setStop("2s"), reader);

    assertThat(specification.getRun()).isEqualTo("always");
    assertThat(specification.getCommand()).containsExactly("/bin/server");
    assertThat(specification.getPath()).containsExactly("/opt/tools/bin", "bin");
    assertThat(specification.getDir()).isEqualTo("api");
    assertThat(specification.getEnv()).containsExactly(Map.entry("GREETING", "hi"), Map.entry("LANG", "C"));
    assertThat(specification.getReady().getHttp()).isEqualTo("http://127.0.0.1:8080/ready");
    assertThat(specification.getStop()).isEqualTo("2s");
    assertThat(reader.getKeys()).containsExactly("run", "command", "path", "dir", "env", "ready", "stop");
  }

  @Test
  void hasNoPathNoEnvAndNoReadyWhenAWorkloadSetsNone() {
    FakeKeyReader reader = new FakeKeyReader();

    WorkloadSpecification specification = type.specify(createTask(), reader);

    assertThat(specification.getPath()).isEmpty();
    assertThat(specification.getEnv()).isEmpty();
    assertThat(specification.getDir()).isNull();
    assertThat(specification.getReady()).isNull();
    assertThat(specification.getStop()).isNull();
    assertThat(reader.getKeys()).containsExactly("run", "command");
  }

  @Test
  void keepsTheLastValueOfAVariableSetTwice() {
    WorkloadSpecification specification = type.specify(createTask().setEnv("GREETING", "hi").setEnv("GREETING",
        "hello"), new FakeKeyReader());

    assertThat(specification.getEnv()).containsExactly(Map.entry("GREETING", "hello"));
  }

  @Test
  void failsWithoutARun() {
    assertThat(catchFailure(new Workload("web").setCommand(List.of("/bin/server")))).isInstanceOf(
        ProjectException.class).hasMessage("workloads.web has no run.");
  }

  @Test
  void failsWithoutACommand() {
    assertThat(catchFailure(new Workload("web").setRun("once"))).isInstanceOf(ProjectException.class)
        .hasMessage("workloads.web has no command.");
  }

  @Test
  void failsOnARunThatIsNeitherAlwaysNorOnceAtItsValueWithoutTheValue() {
    Location location = new Location("cloudeko.yaml", 4, 10);

    assertThat(catchFailure(createTask().setRun(new Literal<>("hunter2", location)))).isInstanceOf(
        ProjectException.class).hasMessage("cloudeko.yaml:4:10: workloads.migrate.run must be always or once.");
  }

  @Test
  void failsOnAnEmptyCommandAtItsValue() {
    Location location = new Location("cloudeko.yaml", 5, 14);

    assertThat(catchFailure(createTask().setCommand(new Literal<>(List.of(), location)))).isInstanceOf(
        ProjectException.class).hasMessage("cloudeko.yaml:5:14: workloads.migrate.command is empty.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "500ms", "10s", "2m" })
  void takesAStopInMillisecondsSecondsOrMinutes(String stop) {
    assertThat(type.specify(createTask().setStop(stop), new FakeKeyReader()).getStop()).isEqualTo(stop);
  }

  @ParameterizedTest
  @ValueSource(strings = { "hunter2", "10", "10h", "s", "1.5s", "-1s", "" })
  void failsOnAStopThatIsNotADurationAtItsValueWithoutTheValue(String stop) {
    Location location = new Location("cloudeko.yaml", 7, 11);

    assertThat(catchFailure(createTask().setStop(new Literal<>(stop, location)))).isInstanceOf(ProjectException.class)
        .hasMessage("cloudeko.yaml:7:11: workloads.migrate.stop must be a number with ms, s or m, such as 10s.");
  }

  @Test
  void leavesTheChecksOfAnUnknownRunToTheApply() {
    WorkloadSpecification specification = type.specify(createTask().setRun(new VariableReference("run")),
        new FakeKeyReader());

    assertThat(specification.getRun()).isNull();
    assertThat(specification.getReady()).isNull();
  }

  @Test
  void leavesAnUnknownCommandAndPathUnknown() {
    WorkloadSpecification specification = type.specify(createServer()
        .setCommand(new ValueList<String>().add(new VariableReference("program")))
        .setPath(new ValueList<String>().add(new VariableReference("tools"))), new FakeKeyReader());

    assertThat(specification.getCommand()).isNull();
    assertThat(specification.getPath()).isNull();
  }

  @Test
  void readsAndWritesItsAttributesAsJson() {
    JsonObject json = new JsonObject().put("data", "/data/workloads/web").put("runtime", "/run/dev/web").put("pid", 7)
        .put("exit", 0).put("stop", "10s");

    WorkloadStatus attributes = type.attributesFromJson(json);

    assertThat(attributes.getRuntime()).isEqualTo("/run/dev/web");
    assertThat(attributes.getPid()).isEqualTo(7L);
    assertThat(attributes.getExit()).isZero();
    assertThat(type.toJson(attributes)).isEqualTo(json);
  }
}
