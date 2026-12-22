package dev.cloudeko.it.workload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.WorkloadLogging;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class WorkloadLoggingTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private EchoProject echo;
  private Environment dev;

  private WorkloadLogging logging() {
    return dev.workload("echo").logging();
  }

  private List<LogLine> awaitLines(List<LogLine> lines, int count) throws InterruptedException {
    long deadline = System.nanoTime() + TIMEOUT.toNanos();
    while (lines.size() < count && System.nanoTime() < deadline) {
      Thread.sleep(20);
    }
    return List.copyOf(lines);
  }

  private List<LogLine> follow(ReadStream<LogLine> stream) {
    List<LogLine> lines = new CopyOnWriteArrayList<>();
    stream.handler(lines::add);
    return lines;
  }

  @Test
  void readsTheLastLinesOfBothStreamsInTheOrderTheyWereWritten() throws TimeoutException, IOException,
      InterruptedException {
    echo.write("out", "one");
    echo.write("err", "two");
    echo.write("out", "three");

    List<LogLine> lines = logging().last(3).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getWorkload, LogLine::getStream, LogLine::getText).containsExactly(tuple(
        "echo", LogStream.STDOUT, "one"), tuple("echo", LogStream.STDERR, "two"),
        tuple("echo", LogStream.STDOUT,
            "three"));
  }

  @Test
  void readsNoLineOfStandardErrorFromStandardOutput() throws TimeoutException, IOException, InterruptedException {
    echo.write("out", "one");
    echo.write("err", "two");
    echo.write("out", "three");

    List<LogLine> lines = logging().stdout().last(10).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("listening", "one", "three");
    assertThat(lines).allMatch(line -> line.getStream() == LogStream.STDOUT);
  }

  @Test
  void readsNoLineOfStandardOutputFromStandardError() throws TimeoutException, IOException, InterruptedException {
    echo.write("out", "one");
    echo.write("err", "two");
    echo.write("err", "three");

    List<LogLine> lines = logging().stderr().last(10).await(TIMEOUT);

    assertThat(lines).extracting(LogLine::getText).containsExactly("two", "three");
    assertThat(lines).allMatch(line -> line.getStream() == LogStream.STDERR);
  }

  @Test
  void readsTheLastLinesOfOneStreamOnly() throws TimeoutException, IOException, InterruptedException {
    echo.write("out", "one");
    echo.write("err", "two");
    echo.write("out", "three");
    echo.write("err", "four");

    assertThat(logging().stdout().last(1).await(TIMEOUT)).extracting(LogLine::getText).containsExactly("three");
    assertThat(logging().stderr().last(1).await(TIMEOUT)).extracting(LogLine::getText).containsExactly("four");
  }

  @Test
  void readsNoLineWithZeroLines() throws TimeoutException {
    assertThat(logging().last(0).await(TIMEOUT)).isEmpty();
  }

  @Test
  void readsNoLineOfAWorkloadThatWroteNone() throws TimeoutException {
    assertThat(dev.workload("quiet").logging().last(10).await(TIMEOUT)).isEmpty();
    assertThat(dev.workload("quiet").logging().stderr().last(10).await(TIMEOUT)).isEmpty();
  }

  @Test
  void readsNoStandardErrorOfAWorkloadThatWroteOnlyStandardOutput() throws TimeoutException {
    assertThat(logging().stderr().last(10).await(TIMEOUT)).isEmpty();
  }

  @Test
  void streamsALineWrittenAfterItStarted() throws TimeoutException, IOException, InterruptedException {
    List<LogLine> lines = follow(logging().stream().await(TIMEOUT));

    echo.write("out", "after");

    assertThat(awaitLines(lines, 1)).extracting(LogLine::getStream, LogLine::getText).containsExactly(tuple(
        LogStream.STDOUT, "after"));
  }

  @Test
  void streamsNoLineWrittenBeforeItStarted() throws TimeoutException, IOException, InterruptedException {
    echo.write("out", "before");
    List<LogLine> lines = follow(logging().stream().await(TIMEOUT));

    echo.write("err", "after");

    assertThat(awaitLines(lines, 1)).extracting(LogLine::getText).containsExactly("after");
  }

  @Test
  void streamsBothStreamsInTheOrderTheyWereWritten() throws TimeoutException, IOException, InterruptedException {
    List<LogLine> lines = follow(logging().stream().await(TIMEOUT));

    echo.write("out", "one");
    echo.write("err", "two");
    echo.write("out", "three");

    assertThat(awaitLines(lines, 3)).extracting(LogLine::getStream, LogLine::getText).containsExactly(tuple(
        LogStream.STDOUT, "one"), tuple(LogStream.STDERR, "two"), tuple(LogStream.STDOUT, "three"));
  }

  @Test
  void streamsOnlyStandardError() throws TimeoutException, IOException, InterruptedException {
    List<LogLine> lines = follow(logging().stderr().stream().await(TIMEOUT));

    echo.write("out", "one");
    echo.write("err", "two");
    echo.write("out", "three");
    echo.write("err", "four");

    assertThat(awaitLines(lines, 2)).extracting(LogLine::getText).containsExactly("two", "four");
    assertThat(lines).allMatch(line -> line.getStream() == LogStream.STDERR);
  }

  @Test
  void streamsOnlyStandardOutput() throws TimeoutException, IOException, InterruptedException {
    List<LogLine> lines = follow(logging().stdout().stream().await(TIMEOUT));

    echo.write("err", "one");
    echo.write("out", "two");

    assertThat(awaitLines(lines, 1)).extracting(LogLine::getText).containsExactly("two");
    Thread.sleep(200);
    assertThat(lines).allMatch(line -> line.getStream() == LogStream.STDOUT);
  }

  @Test
  void stopsStreamingOnceItIsClosed() throws TimeoutException, IOException, InterruptedException {
    ReadStream<LogLine> stream = logging().stream().await(TIMEOUT);
    List<LogLine> lines = follow(stream);
    echo.write("out", "one");
    awaitLines(lines, 1);

    stream.handler(null);
    echo.write("out", "two");
    Thread.sleep(300);

    assertThat(lines).extracting(LogLine::getText).containsExactly("one");
    assertThat(logging().last(1).await(TIMEOUT)).extracting(LogLine::getText).containsExactly("two");
  }

  @Test
  void endsTheStreamWhenTheWorkloadRestarts() throws TimeoutException {
    Future<List<LogLine>> streamed = logging().stream().compose(stream -> stream.collect(Collectors.toList()));

    dev.workload("echo").restart().await(TIMEOUT);

    assertThat(streamed.await(TIMEOUT)).isEmpty();
  }

  @Test
  void endsTheStreamOfAOnceThatExited() throws TimeoutException {
    assertThat(dev.workload("quiet").logging().stream().compose(stream -> stream.collect(Collectors.toList())).await(
        TIMEOUT)).isEmpty();
  }

  @BeforeEach
  void applyEcho(ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws IOException, TimeoutException {
    echo = new EchoProject(project);
    dev = orchestrators.deploy(project, services).environment("dev");
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
  }
}
