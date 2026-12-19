package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import com.google.protobuf.Duration;
import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.Workload;
import dev.cloudeko.engine.WorkloadState;
import dev.cloudeko.engine.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.ListProcessesRequest;
import dev.cloudeko.supervisor.api.v1.Process;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ApplicationTest extends ProjectTest {

  private List<Process> processes() throws TimeoutException {
    return supervisor.listProcesses(ListProcessesRequest.getDefaultInstance()).await(TIMEOUT).getProcessesList();
  }

  private List<String> dataFilesContaining(String text) throws IOException {
    try (Stream<Path> files = Files.walk(data)) {
      return files.filter(Files::isRegularFile).filter(file -> {
        try {
          return Files.readString(file).contains(text);
        } catch (IOException failure) {
          return false;
        }
      }).map(Path::toString).toList();
    }
  }

  @Test
  void appliesEveryResourceAgainstTheServices() throws TimeoutException, IOException {
    setToken("s3cret");

    Plan plan = dev().plan().update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress).containsExactlyInAnyOrder("artifacts.app",
        "builds.version", "files.config", "secrets.token", "workloads.migrate", "workloads.web", "workloads.client");
    WorkloadStatus web = dev().workloads().get("web").status().await(TIMEOUT);
    assertThat(web.getState()).isEqualTo(WorkloadState.RUNNING);
    assertThat(get(web.getUrl())).isEqualTo("hello s3cret greeting=hello 1.0");
    assertThat(data.resolve("workloads/migrate/migrated.txt")).hasContent("migrated");
    assertThat(data.resolve("workloads/client/url.txt")).hasContent(web.getUrl());
    assertThat(processes()).extracting(Process::getId).containsExactlyInAnyOrder("hello/migrate", "hello/web",
        "hello/client");
  }

  @Test
  void plansNothingAfterAnApply() throws TimeoutException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void neverWritesTheSecretOutsideTheFilesThatNeedIt() throws TimeoutException, IOException {
    setToken("s3cret");

    Plan plan = dev().plan().update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).allSatisfy(change -> assertThat(change.toJson().encode()).doesNotContain("s3cret"));
    assertThat(dataFilesContaining("s3cret")).isEmpty();
  }

  @Test
  void replacesTheWorkloadWhenItsBuildChanged() throws TimeoutException, IOException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    String url = dev().workloads().get("web").status().await(TIMEOUT).getUrl();
    Files.writeString(project.resolve("build/VERSION"), "2.0\n");

    Plan plan = dev().plan().update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress, Change::getAction).contains(
        tuple("builds.version", ChangeAction.UPDATE),
        tuple("workloads.web", ChangeAction.REPLACE));
    assertThat(dev().workloads().get("web").status().await(TIMEOUT).getUrl()).isEqualTo(url);
    assertThat(get(url)).isEqualTo("hello s3cret greeting=hello 2.0");
  }

  @Test
  void leavesAWorkloadStoppedOutsideTheEngineUntilItIsReplaced() throws TimeoutException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    supervisor.stopProcess(StopProcessRequest.newBuilder().setId("hello/web").setTimeout(Duration
        .newBuilder().setSeconds(5)).build())
        .await(TIMEOUT);

    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(dev().workloads().get("web").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.STARTING);
    Plan plan = dev().plan().replace("workloads.web").update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress).containsExactly("workloads.web");
    assertThat(dev().workloads().get("web").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.RUNNING);
  }

  @Test
  void hasTheSupervisorStartAKilledWorkloadAgain() throws TimeoutException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    WorkloadStatus before = dev().workloads().get("web").status().await(TIMEOUT);
    ProcessHandle.of(before.getPid()).orElseThrow().destroyForcibly();

    WorkloadStatus after = dev().workloads().get("web").status().await(TIMEOUT);
    while (after.getRestarts() == 0 || after.getState() != WorkloadState.RUNNING) {
      vertx.timer(100).await(TIMEOUT);
      after = dev().workloads().get("web").status().await(TIMEOUT);
    }

    assertThat(before.getRestarts()).isZero();
    assertThat(after.getRestarts()).isEqualTo(1);
    assertThat(after.getPid()).isNotEqualTo(before.getPid());
    String body = null;
    while (body == null) {
      try {
        body = get(after.getUrl());
      } catch (Exception failure) {
        vertx.timer(100).await(TIMEOUT);
      }
    }
    assertThat(body).isEqualTo("hello s3cret greeting=hello 1.0");
    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(dev().workloads().get("migrate").status().await(TIMEOUT).getRestarts()).isZero();
  }

  @Test
  void failsToPlanWithoutTheSecretAndNamesTheCommand() {
    Throwable failure = catchThrowable(() -> dev().plan().update().await(TIMEOUT));

    assertThat(failure).hasMessageContaining("secrets.token has no value. Set one with cloudeko secret set token.");
  }

  @Test
  void destroysEverythingItApplied() throws TimeoutException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    Plan plan = dev().plan().destroy().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).hasSize(7).allMatch(change -> change.getAction() == ChangeAction.DELETE);
    assertThat(processes()).isEmpty();
    assertThat(artifacts.listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();
    assertThat(dev().workloads().list().await(TIMEOUT)).isEmpty();
    assertThat(dev().secrets().list().await(TIMEOUT)).isEmpty();
  }

  @Test
  void keepsItsStateForTheNextEngine() throws TimeoutException {
    setToken("s3cret");
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    engine = deploy();

    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
    assertThat(dev().workloads().list().await(TIMEOUT)).extracting(Workload::getName)
        .containsExactlyInAnyOrder("migrate", "web", "client");
  }
}
