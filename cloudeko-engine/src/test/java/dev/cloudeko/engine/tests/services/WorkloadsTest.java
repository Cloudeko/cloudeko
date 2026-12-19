package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.engine.LogLine;
import dev.cloudeko.engine.LogOptions;
import dev.cloudeko.engine.LogStream;
import dev.cloudeko.engine.Workload;
import dev.cloudeko.engine.WorkloadState;
import dev.cloudeko.engine.WorkloadStatus;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class WorkloadsTest extends ProjectTest {

  private void apply() throws TimeoutException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);
  }

  private List<LogLine> read(String workload, LogOptions options) throws TimeoutException {
    return dev().workloads().get(workload).logs(options).compose(stream -> stream.collect(Collectors.toList())).await(
        TIMEOUT);
  }

  @Test
  void listsTheWorkloadsOfTheState() throws TimeoutException {
    assertThat(dev().workloads().list().await(TIMEOUT)).isEmpty();

    apply();

    assertThat(dev().workloads().list().await(TIMEOUT)).extracting(Workload::getName).containsExactlyInAnyOrder(
        "migrate", "web", "client");
  }

  @Test
  void hasTheStatusOfARunningWorkload() throws TimeoutException {
    apply();

    WorkloadStatus status = dev().workloads().get("web").status().await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(status.getPid()).isPositive();
    assertThat(status.getUrl()).isEqualTo("http://127.0.0.1:" + status.getPorts().get("http"));
    assertThat(status.getExitCode()).isNull();
  }

  @Test
  void hasTheStatusOfAWorkloadThatRanOnce() throws TimeoutException {
    apply();

    WorkloadStatus status = dev().workloads().get("migrate").status().await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.SUCCEEDED);
    assertThat(status.getExitCode()).isZero();
    assertThat(status.getPid()).isNull();
    assertThat(status.getPorts()).isEmpty();
  }

  @Test
  void hasTheStatusOfAWorkloadThatFailed() throws TimeoutException, IOException {
    Files.writeString(project.resolve("cloudeko.yaml"), Files.readString(project.resolve("cloudeko.yaml")).replace(
        "echo migrated > migrated.txt", "exit 2"));
    engine = deploy();
    setToken("s3cret");

    assertThat(catchThrowable(() -> dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT))).isNotNull();

    WorkloadStatus status = dev().workloads().get("migrate").status().await(TIMEOUT);
    assertThat(status.getState()).isEqualTo(WorkloadState.FAILED);
    assertThat(status.getExitCode()).isEqualTo(2);
  }

  @Test
  void hasTheStatusOfAWorkloadThatNeverRan() throws TimeoutException {
    WorkloadStatus status = dev().workloads().get("web").status().await(TIMEOUT);

    assertThat(status.getState()).isEqualTo(WorkloadState.STOPPED);
    assertThat(status.getUrl()).isNull();
    assertThat(status.getPid()).isNull();
  }

  @Test
  void readsTheLastLinesOfAWorkload() throws TimeoutException {
    apply();
    WorkloadStatus status = dev().workloads().get("web").status().await(TIMEOUT);

    List<LogLine> lines = read("web", new LogOptions().setLines(10));

    assertThat(lines).singleElement().satisfies(line -> {
      assertThat(line.getWorkload()).isEqualTo("web");
      assertThat(line.getStream()).isEqualTo(LogStream.STDOUT);
      assertThat(line.getText()).isEqualTo("listening on " + status.getPorts().get("http"));
      assertThat(line.getTime()).isNotNull();
    });
  }

  @Test
  void readsBothStreamsOfAWorkload() throws TimeoutException, IOException {
    Files.writeString(project.resolve("cloudeko.yaml"), Files.readString(project.resolve("cloudeko.yaml")).replace(
        "echo migrated > migrated.txt", "echo out; echo err >&2; echo migrated > migrated.txt"));
    engine = deploy();
    apply();

    List<LogLine> lines = read("migrate", new LogOptions().setLines(10));

    assertThat(lines).extracting(LogLine::getStream, LogLine::getText).containsExactlyInAnyOrder(
        tuple(LogStream.STDOUT, "out"), tuple(
            LogStream.STDERR, "err"));
  }

  @Test
  void readsNoLinesWhenNoneAreAsked() throws TimeoutException {
    apply();

    assertThat(read("migrate", new LogOptions())).isEmpty();
  }

  @Test
  void readsOnlyTheLastLinesAsked() throws TimeoutException, IOException {
    Files.writeString(project.resolve("cloudeko.yaml"), Files.readString(project.resolve("cloudeko.yaml")).replace(
        "echo migrated > migrated.txt", "echo one; echo two; echo three"));
    engine = deploy();
    apply();

    assertThat(read("migrate", new LogOptions().setLines(2))).extracting(LogLine::getText).containsExactly("two",
        "three");
  }

  @Test
  void followsAWorkloadUntilItIsStopped() throws TimeoutException {
    apply();
    Future<List<LogLine>> followed = dev().workloads().get("web").logs(new LogOptions().setLines(10).setFollow(true))
        .compose(stream -> stream.collect(Collectors.toList()));

    dev().plan().destroy().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(followed.await(TIMEOUT)).extracting(LogLine::getText).singleElement().asString().startsWith(
        "listening on ");
  }

  @Test
  void failsToReadTheLinesOfAWorkloadThatNeverRan() {
    assertThat(catchThrowable(() -> read("web", new LogOptions().setLines(10)))).isInstanceOf(
        IllegalStateException.class).hasMessage("workloads.web has no logs, as it has not run.");
  }

  @Test
  void setsListsAndDeletesSecrets() throws TimeoutException {
    dev().secrets().set("token", Buffer.buffer("s3cret")).await(TIMEOUT);

    assertThat(dev().secrets().list().await(TIMEOUT)).containsExactly("token");
    dev().secrets().delete("token").await(TIMEOUT);
    assertThat(dev().secrets().list().await(TIMEOUT)).isEmpty();
  }

  @Test
  void keepsASecretForEveryEngineOfTheDataFolder() throws TimeoutException, IOException {
    dev().secrets().set("token", Buffer.buffer("s3cret")).await(TIMEOUT);

    engine = deploy();

    assertThat(dev().secrets().list().await(TIMEOUT)).containsExactly("token");
    assertThat(Files.readString(data.resolve("secrets.json"))).doesNotContain("s3cret");
  }
}
