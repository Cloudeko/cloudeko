package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.runtime.LoggingRequest;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.kms.SecretType;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.runtime.testing.fake.FakeProviderFactory;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import dev.cloudeko.runtime.workload.WorkloadState;
import io.vertx.core.streams.ReadStream;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WorkloadLoggingTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final List<String> calls = new ArrayList<>();
  private final FakeWorkloadProvider fakeWorkloads = new FakeWorkloadProvider();

  private Environment deployDev(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    List<ProviderFactory<?, ?, ?>> factories = List.of(new FakeProviderFactory(new FakeProvider(new ArtifactType(),
        calls)), new FakeProviderFactory(new FakeProvider(new BuildType(), calls)), new FakeProviderFactory(
            new FakeProvider(new SecretType(), calls)),
        fakeWorkloads);
    return orchestrators.deployWith(project, factories).environment("dev");
  }

  private Environment applyDev(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = deployDev(project, orchestrators);
    dev.apply(dev.plan().update().await(TIMEOUT)).await(TIMEOUT);
    return dev;
  }

  private LogLine line(LogStream stream, String text) {
    return new LogLine().setWorkload("weather").setStream(stream).setTime(Instant.now()).setText(text);
  }

  private LoggingRequest onlyRequest() {
    assertThat(fakeWorkloads.getRequests()).hasSize(1);
    return fakeWorkloads.getRequests().getFirst();
  }

  @Test
  void readsTheLastLinesOfBothStreamsInTheOrderTheyWereWritten(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    List<LogLine> lines = dev.workload("weather").logging().last(10).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getStream, LogLine::getText).containsExactly(tuple(LogStream.STDOUT, "one"),
        tuple(LogStream.STDERR, "two"), tuple(LogStream.STDOUT, "three"));
    assertThat(onlyRequest().getStreams()).containsExactlyInAnyOrder(LogStream.STDOUT, LogStream.STDERR);
    assertThat(onlyRequest().getAddress().toString()).isEqualTo("workloads.weather");
    assertThat(onlyRequest().getLastLines()).isEqualTo(10);
    assertThat(onlyRequest().isFollowed()).isFalse();
  }

  @Test
  void readsTheLastLinesOfStandardOutputOnly(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    List<LogLine> lines = dev.workload("weather").logging().stdout().last(10).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("one", "three");
    assertThat(lines).noneMatch(line -> line.getStream() == LogStream.STDERR);
    assertThat(onlyRequest().getStreams()).containsExactly(LogStream.STDOUT);
  }

  @Test
  void readsTheLastLinesOfStandardErrorOnly(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    List<LogLine> lines = dev.workload("weather").logging().stderr().last(10).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("two");
    assertThat(lines).noneMatch(line -> line.getStream() == LogStream.STDOUT);
    assertThat(onlyRequest().getStreams()).containsExactly(LogStream.STDERR);
  }

  @Test
  void readsOnlyAsManyLinesAsAsked(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    List<LogLine> lines = dev.workload("weather").logging().last(2).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("two", "three");
  }

  @Test
  void readsNoLineWhenNoneIsAsked(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    assertThat(dev.workload("weather").logging().last(0).await(TIMEOUT)).isEmpty();
    assertThat(onlyRequest().getLastLines()).isZero();
  }

  @Test
  void readsNoLineOfAWorkloadThatWroteNone(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    fakeWorkloads.write("frontend", List.of());

    assertThat(dev.workload("frontend").logging().last(10).await(TIMEOUT)).isEmpty();
    assertThat(dev.workload("frontend").logging().stdout().last(10).await(TIMEOUT)).isEmpty();
  }

  @Test
  void failsOnANegativeNumberOfLinesWithoutAskingTheProvider(ProjectFolder project,
      OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    assertThat(List.of(dev.workload("weather").logging(), dev.workload("weather").logging().stdout(), dev.workload(
        "weather").logging().stderr())).allSatisfy(output -> assertThat(
            catchThrowable(() -> output.last(-1).await(
                TIMEOUT)))
            .isInstanceOf(IllegalArgumentException.class).hasMessage(
                "The number of last lines must be 0 or more, and is -1."));
    assertThat(fakeWorkloads.getRequests()).isEmpty();
  }

  @Test
  void streamsOnlyTheLinesWrittenFromNowOn(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.workload("weather").logging().stream().await(TIMEOUT);

    assertThat(onlyRequest().isFollowed()).isTrue();
    assertThat(onlyRequest().getLastLines()).isZero();
    assertThat(onlyRequest().getStreams()).containsExactlyInAnyOrder(LogStream.STDOUT, LogStream.STDERR);
  }

  @Test
  void streamsOneStreamOnly(ProjectFolder project, OrchestratorDeployer orchestrators) throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    dev.workload("weather").logging().stdout().stream().await(TIMEOUT);
    dev.workload("weather").logging().stderr().stream().await(TIMEOUT);

    assertThat(fakeWorkloads.getRequests()).extracting(LoggingRequest::getStreams).containsExactly(Set.of(
        LogStream.STDOUT), Set.of(LogStream.STDERR));
    assertThat(fakeWorkloads.getRequests()).allMatch(LoggingRequest::isFollowed);
  }

  @Test
  void closesTheStreamOfTheProviderWhenItsHandlerIsNull(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);
    ReadStream<LogLine> stream = dev.workload("weather").logging().stream().await(TIMEOUT);
    stream.handler(_ -> {
    });

    stream.handler(null);

    assertThat(fakeWorkloads.getStreams()).singleElement().satisfies(opened -> assertThat(opened.isClosed())
        .isTrue());
  }

  @Test
  void failsOnTheLogsOfAWorkloadThatHasNotRun(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = deployDev(project, orchestrators);

    assertThat(catchThrowable(() -> dev.workload("frontend").logging().last(10).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("workloads.frontend has no logs, as it has not run.");
    assertThat(catchThrowable(() -> dev.workload("frontend").logging().stream().await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("workloads.frontend has no logs, as it has not run.");
  }

  @Test
  void failsWhenTheProviderOfWorkloadsShowsNoLogs(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = orchestrators.deploy(project, List.of(new FakeProvider(new ArtifactType(), calls),
        new FakeProvider(new BuildType(), calls), new FakeProvider(new SecretType(), calls), new FakeProvider(
            new WorkloadType(), calls)))
        .environment("dev");

    assertThat(catchThrowable(() -> dev.workload("weather").logging().last(10).await(TIMEOUT))).isInstanceOf(
        IllegalStateException.class).hasMessage("The provider of workloads shows no logs.");
  }

  @Test
  void showsTheStatusFromTheProvider(ProjectFolder project, OrchestratorDeployer orchestrators)
      throws TimeoutException {
    Environment dev = applyDev(project, orchestrators);

    assertThat(dev.workload("weather").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.RUNNING);
    dev.workload("weather").stop().await(TIMEOUT);
    assertThat(dev.workload("weather").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.STOPPED);
    dev.workload("weather").start().await(TIMEOUT);
    assertThat(dev.workload("weather").status().await(TIMEOUT).getState()).isEqualTo(WorkloadState.RUNNING);
  }

  @BeforeEach
  void copyExample(ProjectFolder project) {
    project.copy("weather");
    fakeWorkloads.write("weather", List.of(line(LogStream.STDOUT, "one"), line(LogStream.STDERR, "two"), line(
        LogStream.STDOUT, "three")));
  }
}
