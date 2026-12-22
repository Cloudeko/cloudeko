package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.app.WorkloadCleanup;
import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.aesh.command.invocation.CommandInvocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ConsoleExtension.class)
class WorkloadCleanupTest {

  private final TestEnvironment environment = new TestEnvironment();

  @Test
  void stopsTheWatchedEnvironment(CommandInvocation invocation, Console console) {
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment);

    cleanup.run();

    assertThat(environment.getStops()).isOne();
    assertThat(console.output()).isEmpty();
  }

  @Test
  void stopsOnceWhenItRunsTwice(CommandInvocation invocation) {
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment);

    cleanup.run();
    cleanup.run();

    assertThat(environment.getStops()).isOne();
  }

  @Test
  void stopsOnceWhenTheEndAndTheHookRunTogether(CommandInvocation invocation) throws InterruptedException {
    Promise<Void> stop = Promise.promise();
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment.setStop(stop.future()));
    Thread end = Thread.ofVirtual().start(cleanup);
    assertThat(environment.getStopped().await(10, TimeUnit.SECONDS)).isTrue();
    Thread hook = Thread.ofVirtual().start(cleanup);

    stop.complete();

    assertThat(end.join(Duration.ofSeconds(10))).isTrue();
    assertThat(hook.join(Duration.ofSeconds(10))).isTrue();
    assertThat(environment.getStops()).isOne();
  }

  @Test
  void waitsForARunningCleanupBeforeItReleases(CommandInvocation invocation) throws InterruptedException {
    Promise<Void> stop = Promise.promise();
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment.setStop(stop.future()));
    Thread hook = Thread.ofVirtual().start(cleanup);
    assertThat(environment.getStopped().await(10, TimeUnit.SECONDS)).isTrue();

    Thread release = Thread.ofVirtual().start(cleanup::release);

    assertThat(release.join(Duration.ofMillis(200))).isFalse();
    stop.complete();
    assertThat(release.join(Duration.ofSeconds(10))).isTrue();
    assertThat(hook.join(Duration.ofSeconds(10))).isTrue();
  }

  @Test
  void stopsNothingWithoutAnEnvironment(CommandInvocation invocation, Console console) {
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);

    cleanup.run();

    assertThat(environment.getStops()).isZero();
    assertThat(console.output()).isEmpty();
  }

  @Test
  void stopsNothingOnceTheEnvironmentIsReleased(CommandInvocation invocation) {
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment);
    cleanup.release();

    cleanup.run();

    assertThat(environment.getStops()).isZero();
  }

  @Test
  void stopsTheEnvironmentWatchedLast(CommandInvocation invocation) {
    TestEnvironment last = new TestEnvironment();
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment);
    cleanup.release();
    cleanup.watch(last);

    cleanup.run();

    assertThat(environment.getStops()).isZero();
    assertThat(last.getStops()).isOne();
  }

  @Test
  void printsWhyTheWorkloadsDidNotStopAndDoesNotTryAgain(CommandInvocation invocation, Console console) {
    WorkloadCleanup cleanup = new WorkloadCleanup(invocation);
    cleanup.watch(environment.setStop(Future.failedFuture(new IllegalStateException("the supervisor is gone"))));

    cleanup.run();
    cleanup.run();

    assertThat(console.output()).isEqualTo("The workloads did not stop: the supervisor is gone\n");
    assertThat(environment.getStops()).isOne();
  }
}
