package dev.cloudeko.runtime.supervisor.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.TcpReadyCheck;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.LoggingRequest;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import dev.cloudeko.runtime.supervisor.WorkloadType;
import dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProvider;
import dev.cloudeko.runtime.supervisor.impl.SupervisorWorkloadProviderFactory;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import dev.cloudeko.supervisor.api.v1.CommandLine;
import dev.cloudeko.supervisor.api.v1.RestartPolicy;
import dev.cloudeko.supervisor.api.v1.StartProcessRequest;
import dev.cloudeko.supervisor.api.v1.StopProcessRequest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.streams.ReadStream;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WorkloadLogsTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final ResourceAddress MIGRATE = new ResourceAddress("workloads.migrate");

  private static final ResourceAddress TICKER = new ResourceAddress("workloads.ticker");

  private static final Set<LogStream> BOTH = Set.of(LogStream.STDOUT, LogStream.STDERR);

  private SupervisorWorkloadProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) {
    provider = new SupervisorWorkloadProviderFactory().create(vertx, new ProviderOptions()
        .setSupervisorSocket(services.getSupervisorSocket())
        .setProjectFolder(project.getFolder().toString())
        .setDataFolder(project.getDataFolder().toString())
        .setEnvironmentFolder(project.getDataFolder() + "/environments/dev")
        .setRuntimeFolder(project.getRuntimeFolder().toString())
        .setApplication("weather")
        .setEnvironment("dev"));
  }

  private WorkloadStatus apply(Workload workload) throws TimeoutException {
    WorkloadSpecification specification = new WorkloadType().specify(workload, new FakeKeyReader());
    return provider.apply(new ApplyRequest<WorkloadSpecification, WorkloadStatus>().setAddress(workload.getAddress())
        .setSpecification(specification)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private void runTask(String script) throws TimeoutException {
    apply(new Workload("migrate").setRun("once").setCommand(List.of("/bin/sh", "-c", script)));
  }

  private void startTicker(ProjectFolder project, ServiceDeployment services) throws TimeoutException {
    services.getSupervisor().startProcess(StartProcessRequest.newBuilder()
        .setId("weather/dev/ticker")
        .setCommandLine(CommandLine.newBuilder()
            .setProgram("/bin/sh")
            .addAllArguments(List.of("-c", "echo before; i=0; while true; do i=$((i+1)); echo tick $i; "
                + "echo tock $i >&2; sleep 0.1; done"))
            .setWorkingFolder(project.getFolder().toString()))
        .setRestartPolicy(RestartPolicy.RESTART_POLICY_NEVER)
        .build()).await(TIMEOUT);
  }

  private void startLate(ProjectFolder project, ServiceDeployment services) throws TimeoutException {
    services.getSupervisor().startProcess(StartProcessRequest.newBuilder()
        .setId("weather/dev/late")
        .setCommandLine(CommandLine.newBuilder()
            .setProgram("/bin/sh")
            .addAllArguments(List.of("-c", "sleep 1; echo late; sleep 30"))
            .setWorkingFolder(project.getFolder().toString()))
        .setRestartPolicy(RestartPolicy.RESTART_POLICY_NEVER)
        .build()).await(TIMEOUT);
  }

  private Future<List<LogLine>> readLogs(LoggingRequest request) {
    return provider.logging(request).compose(lines -> lines.collect(Collectors.toList()));
  }

  private LoggingRequest last(ResourceAddress address, Set<LogStream> streams, int lines) {
    return new LoggingRequest().setAddress(address).setStreams(streams).setLastLines(lines);
  }

  private void awaitOutput() throws TimeoutException, InterruptedException {
    long deadline = System.nanoTime() + TIMEOUT.toNanos();
    while (readLogs(last(TICKER, BOTH, 1)).await(TIMEOUT).isEmpty() && System.nanoTime() < deadline) {
      Thread.sleep(50);
    }
  }

  private List<LogLine> awaitLines(List<LogLine> lines, int count) throws InterruptedException {
    long deadline = System.nanoTime() + TIMEOUT.toNanos();
    while (lines.size() < count && System.nanoTime() < deadline) {
      Thread.sleep(50);
    }
    return List.copyOf(lines);
  }

  @Test
  void readsTheLinesOfBothStreamsWithTheNameOfTheWorkload() throws TimeoutException {
    runTask("echo one; echo two >&2; echo three");

    List<LogLine> lines = readLogs(last(MIGRATE, BOTH, 10)).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getWorkload, LogLine::getStream, LogLine::getText)
        .containsExactlyInAnyOrder(tuple("migrate", LogStream.STDOUT, "one"), tuple("migrate", LogStream.STDERR,
            "two"), tuple("migrate", LogStream.STDOUT, "three"));
    assertThat(lines).allSatisfy(line -> assertThat(line.getTime()).isNotNull());
  }

  @Test
  void readsOnlyTheStandardOutput() throws TimeoutException {
    runTask("echo one; echo two >&2; echo three");

    List<LogLine> lines = readLogs(last(MIGRATE, Set.of(LogStream.STDOUT), 10)).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getStream, LogLine::getText).containsExactly(tuple(LogStream.STDOUT, "one"),
        tuple(LogStream.STDOUT, "three"));
  }

  @Test
  void readsOnlyTheStandardError() throws TimeoutException {
    runTask("echo one; echo two >&2; echo three");

    List<LogLine> lines = readLogs(last(MIGRATE, Set.of(LogStream.STDERR), 10)).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getStream, LogLine::getText).containsExactly(tuple(LogStream.STDERR,
        "two"));
  }

  @Test
  void readsTheLastLinesOfOneStreamOnly() throws TimeoutException {
    runTask("echo one; echo two >&2; echo three; echo four >&2");

    List<LogLine> lines = readLogs(last(MIGRATE, Set.of(LogStream.STDOUT), 1)).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("three");
  }

  @Test
  void readsOnlyTheLastLines() throws TimeoutException {
    runTask("for line in 1 2 3 4 5; do echo $line; done");

    List<LogLine> lines = readLogs(last(MIGRATE, BOTH, 2)).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("4", "5");
  }

  @Test
  void readsNoKeptLineWithZeroLines() throws TimeoutException {
    runTask("echo one");

    assertThat(readLogs(last(MIGRATE, BOTH, 0)).await(TIMEOUT)).isEmpty();
  }

  @Test
  void readsNoLineOfAWorkloadThatWroteNone() throws TimeoutException {
    runTask("true");

    assertThat(readLogs(last(MIGRATE, BOTH, 10)).await(TIMEOUT)).isEmpty();
  }

  @Test
  void followsAWorkloadUntilItStops(ServiceDeployment services) throws TimeoutException, IOException,
      URISyntaxException {
    TestPrograms programs = new TestPrograms();
    int port = programs.findFreePort();
    apply(new Workload("web").setRun("always").setCommand(programs.getTcpServer(port))
        .setReady(new TcpReadyCheck(new Literal<>("127.0.0.1:" + port))));
    Future<List<LogLine>> lines = readLogs(last(new ResourceAddress("workloads.web"), BOTH, 10).setFollowed(true));

    services.getSupervisor().stopProcess(StopProcessRequest.newBuilder().setId("weather/dev/web").setTimeout(
        com.google.protobuf.Duration.newBuilder().setSeconds(5)).build()).await(TIMEOUT);

    assertThat(lines.await(TIMEOUT)).extracting(LogLine::getText).contains("listening on tcp");
  }

  @Test
  void followsOnlyTheLinesWrittenAfterItStarted(ProjectFolder project, ServiceDeployment services)
      throws TimeoutException, InterruptedException {
    startTicker(project, services);
    awaitOutput();
    List<LogLine> lines = new CopyOnWriteArrayList<>();

    provider.logging(last(TICKER, Set.of(LogStream.STDOUT), 0).setFollowed(true)).await(TIMEOUT).handler(lines::add);

    assertThat(awaitLines(lines, 3)).hasSizeGreaterThanOrEqualTo(3).allSatisfy(line -> {
      assertThat(line.getStream()).isEqualTo(LogStream.STDOUT);
      assertThat(line.getText()).startsWith("tick ");
    });
  }

  @Test
  void handsOutAFollowBeforeAnyLineIsWritten(ProjectFolder project, ServiceDeployment services)
      throws TimeoutException, InterruptedException {
    startLate(project, services);
    List<LogLine> lines = new CopyOnWriteArrayList<>();

    ReadStream<LogLine> stream = provider.logging(last(new ResourceAddress("workloads.late"), BOTH, 0).setFollowed(
        true)).await(Duration.ofMillis(500));
    stream.handler(lines::add);

    assertThat(awaitLines(lines, 1)).extracting(LogLine::getText).containsExactly("late");
  }

  @Test
  void closesAFollowBeforeAnyLineIsWritten(ProjectFolder project, ServiceDeployment services)
      throws TimeoutException, InterruptedException {
    startLate(project, services);
    List<LogLine> lines = new CopyOnWriteArrayList<>();
    List<Throwable> failures = new CopyOnWriteArrayList<>();
    ReadStream<LogLine> stream = provider.logging(last(new ResourceAddress("workloads.late"), BOTH, 0).setFollowed(
        true)).await(TIMEOUT);
    stream.exceptionHandler(failures::add).handler(lines::add);

    stream.handler(null);
    Thread.sleep(1500);

    assertThat(lines).isEmpty();
    assertThat(failures).isEmpty();
    assertThat(readLogs(last(new ResourceAddress("workloads.late"), BOTH, 1)).await(TIMEOUT)).extracting(
        LogLine::getText).containsExactly("late");
  }

  @Test
  void deliversTheLinesOfAStreamWhoseHandlerIsSetLate() throws TimeoutException, InterruptedException {
    runTask("echo one; echo two");
    ReadStream<LogLine> stream = provider.logging(last(MIGRATE, BOTH, 10)).await(TIMEOUT);
    Thread.sleep(300);

    List<LogLine> lines = stream.collect(Collectors.toList()).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("one", "two");
  }

  @Test
  void stopsReadingOnceItsHandlerIsNull(ProjectFolder project, ServiceDeployment services) throws TimeoutException,
      InterruptedException {
    startTicker(project, services);
    List<LogLine> lines = new CopyOnWriteArrayList<>();
    ReadStream<LogLine> stream = provider.logging(last(TICKER, BOTH, 0).setFollowed(true)).await(TIMEOUT);
    stream.handler(lines::add);
    awaitLines(lines, 2);

    stream.handler(null);
    int read = lines.size();
    String written = readLogs(last(TICKER, Set.of(LogStream.STDOUT), 1)).await(TIMEOUT).getFirst().getText();
    Thread.sleep(500);

    assertThat(lines).hasSize(read);
    assertThat(readLogs(last(TICKER, Set.of(LogStream.STDOUT), 1)).await(TIMEOUT).getFirst().getText()).isNotEqualTo(
        written);
  }

  @Test
  void failsOnARequestThatNamesNoStream() throws TimeoutException {
    runTask("echo one");

    Throwable failure = catchThrowable(() -> readLogs(last(MIGRATE, Set.of(), 10)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The request for the logs of workloads.migrate names no stream.");
  }

  @Test
  void failsOnTheLogsOfAWorkloadThatNeverRan() {
    Throwable failure = catchThrowable(() -> readLogs(last(new ResourceAddress("workloads.ghost"), BOTH, 10)).await(
        TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class)
        .hasMessage("workloads.ghost has no logs, as it has not run.");
  }
}
