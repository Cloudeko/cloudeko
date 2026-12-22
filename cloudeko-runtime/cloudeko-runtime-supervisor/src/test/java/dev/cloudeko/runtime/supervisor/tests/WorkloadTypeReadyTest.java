package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.annotation.HttpReadyCheck;
import dev.cloudeko.model.annotation.ReadyCheck;
import dev.cloudeko.model.annotation.SocketReadyCheck;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.VariableReference;
import dev.cloudeko.runtime.supervisor.WorkloadReady;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorkloadTypeReadyTest {

  private static final Location LOCATION = new Location("cloudeko.yaml", 9, 16);

  private final WorkloadType type = new WorkloadType();

  private Workload createServer(ReadyCheck ready) {
    return new Workload("web").setRun("always").setCommand(List.of("/bin/server")).setReady(ready);
  }

  private WorkloadReady specifyReady(ReadyCheck ready) {
    return type.specify(createServer(ready), new FakeKeyReader()).getReady();
  }

  private Throwable catchFailure(Workload workload) {
    return catchThrowable(() -> type.specify(workload, new FakeKeyReader()));
  }

  @ParameterizedTest
  @ValueSource(strings = { "http://127.0.0.1:8080/ready", "https://example.com", "http://localhost:8080",
      "http://[::1]:8080/health?full=true" })
  void specifiesAnHttpReadyCheck(String url) {
    WorkloadReady ready = specifyReady(new HttpReadyCheck(new Literal<>(url)));

    assertThat(ready.getHttp()).isEqualTo(url);
    assertThat(ready.getTcp()).isNull();
    assertThat(ready.getSocket()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = { "127.0.0.1:5432", "localhost:1", "db.internal:65535", "[::1]:5432" })
  void specifiesATcpReadyCheck(String address) {
    WorkloadReady ready = specifyReady(new TcpReadyCheck(new Literal<>(address)));

    assertThat(ready.getTcp()).isEqualTo(address);
    assertThat(ready.getHttp()).isNull();
    assertThat(ready.getSocket()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = { "web.sock", "run/web.sock", "/run/web.sock" })
  void specifiesASocketReadyCheck(String path) {
    WorkloadReady ready = specifyReady(new SocketReadyCheck(new Literal<>(path)));

    assertThat(ready.getSocket()).isEqualTo(path);
    assertThat(ready.getHttp()).isNull();
    assertThat(ready.getTcp()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = { "/ready", "127.0.0.1:8080", "ftp://example.com/file", "http://", "http:// example.com",
      "http://example.com/a b", "" })
  void failsOnAnHttpReadyCheckThatIsNotAUrlAtItsValue(String url) {
    Throwable failure = catchFailure(createServer(new HttpReadyCheck(new Literal<>(url, LOCATION))));

    assertThat(failure).isInstanceOf(ProjectException.class).hasMessage("cloudeko.yaml:9:16: workloads.web.ready.http is "
        + url + ", which is not an http:// or https:// URL.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "localhost", "5432", ":5432", "localhost:", "localhost:port", "localhost:123456", "localhost:99999",
      "localhost:65536", "localhost:0",
      "::1:5432", "http://localhost:5432", "local host:5432", "" })
  void failsOnATcpReadyCheckThatIsNotAHostAndPortAtItsValue(String address) {
    Throwable failure = catchFailure(createServer(new TcpReadyCheck(new Literal<>(address, LOCATION))));

    assertThat(failure).isInstanceOf(ProjectException.class).hasMessage("cloudeko.yaml:9:16: workloads.web.ready.tcp is "
        + address + ", which is not <HOST>:<PORT>.");
  }

  @Test
  void failsOnAnAlwaysWithoutAReadyCheckNamingEachForm() {
    Workload workload = new Workload("web").setRun("always").setCommand(List.of("/bin/server"));

    assertThat(catchFailure(workload)).isInstanceOf(ProjectException.class).hasMessage(
        "workloads.web runs always, so it requires a ready check: ready: {http: <URL>}, {tcp: <HOST>:<PORT>}, or "
            + "{socket: <PATH>}.");
  }

  @Test
  void failsOnAOnceWithAnyReadyCheck() {
    List<ReadyCheck> checks = List.of(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8080")), new TcpReadyCheck(
        new Literal<>("127.0.0.1:8080")), new SocketReadyCheck(new Literal<>("migrate.sock")));

    assertThat(checks).allSatisfy(ready -> assertThat(catchFailure(new Workload("migrate").setRun("once").setCommand(
        List.of("/bin/migrate")).setReady(ready))).isInstanceOf(ProjectException.class).hasMessage(
            "workloads.migrate runs once, so it cannot have a ready check."));
  }

  @Test
  void leavesAnUnknownReadyCheckUnknown() {
    assertThat(specifyReady(new HttpReadyCheck(new VariableReference("url")))).isNull();
  }

  @Test
  void leavesAReadyCheckOfAnUnknownRunUnchecked() {
    Workload workload = createServer(new TcpReadyCheck(new Literal<>("127.0.0.1:5432"))).setRun(new VariableReference(
        "run"));

    assertThat(type.specify(workload, new FakeKeyReader()).getReady().getTcp()).isEqualTo("127.0.0.1:5432");
  }

  @ParameterizedTest
  @ValueSource(strings = { "0s", "500ms", "60s", "2m" })
  void specifiesTheTimeoutOfAReadyCheck(String timeout) {
    Workload workload = createServer(new TcpReadyCheck(new Literal<>("127.0.0.1:5432"))).setReadyTimeout(timeout);

    WorkloadReady ready = type.specify(workload, new FakeKeyReader()).getReady();

    assertThat(ready.getTimeout()).isEqualTo(timeout);
    assertThat(ready.getTcp()).isEqualTo("127.0.0.1:5432");
  }

  @Test
  void leavesTheTimeoutToTheApplyWhenItIsNotGiven() {
    assertThat(specifyReady(new TcpReadyCheck(new Literal<>("127.0.0.1:5432"))).getTimeout()).isNull();
  }

  @Test
  void readsTheTimeoutWithTheCheckAsTheOneKeyReady() {
    FakeKeyReader reader = new FakeKeyReader();
    Workload workload = createServer(new HttpReadyCheck(new Literal<>("http://127.0.0.1:8080"))).setReadyTimeout(
        "5s");

    type.specify(workload, reader);

    assertThat(reader.getKeys()).containsOnlyOnce("ready").doesNotContain("timeout", "ready.timeout");
  }

  @ParameterizedTest
  @ValueSource(strings = { "hunter2", "10", "10h", "s", "1.5s", "-1s", "" })
  void failsOnATimeoutThatIsNotADurationAtItsValue(String timeout) {
    Workload workload = createServer(new TcpReadyCheck(new Literal<>("127.0.0.1:5432"))).setReadyTimeout(
        new Literal<>(timeout, LOCATION));

    assertThat(catchFailure(workload)).isInstanceOf(ProjectException.class).hasMessage(
        "cloudeko.yaml:9:16: workloads.web.ready.timeout must be a number with ms, s or m, such as 60s.");
  }

  @Test
  void failsOnAOnceWithAReadyTimeout() {
    Workload workload = new Workload("migrate").setRun("once").setCommand(List.of("/bin/migrate")).setReadyTimeout(
        "5s");

    assertThat(catchFailure(workload)).isInstanceOf(ProjectException.class).hasMessage(
        "workloads.migrate runs once, so it cannot have a ready check.");
  }

  @Test
  void failsOnAnAlwaysWithAReadyTimeoutAndNoCheck() {
    Workload workload = new Workload("web").setRun("always").setCommand(List.of("/bin/server")).setReadyTimeout("5s");

    assertThat(catchFailure(workload)).isInstanceOf(ProjectException.class).hasMessageStartingWith(
        "workloads.web runs always, so it requires a ready check: ");
  }

  @Test
  void leavesAReadyCheckWithAnUnknownTimeoutUnknown() {
    Workload workload = createServer(new TcpReadyCheck(new Literal<>("127.0.0.1:5432"))).setReadyTimeout(
        new VariableReference("timeout"));

    assertThat(type.specify(workload, new FakeKeyReader()).getReady()).isNull();
  }
}
