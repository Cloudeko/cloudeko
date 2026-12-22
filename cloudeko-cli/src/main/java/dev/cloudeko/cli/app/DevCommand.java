package dev.cloudeko.cli.app;

import dev.cloudeko.cli.Cloudeko;
import dev.cloudeko.cli.OrchestratorConnection;
import dev.cloudeko.cli.output.LogFollower;
import dev.cloudeko.common.FileSet;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.plan.ApplyResult;
import io.vertx.core.Vertx;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.aesh.command.Command;
import org.aesh.command.CommandDefinition;
import org.aesh.command.CommandResult;
import org.aesh.command.invocation.CommandInvocation;
import org.aesh.command.option.Option;
import org.aesh.command.option.ParentCommand;

@CommandDefinition(name = "dev", description = "Removes the workload processes that an earlier run left, and applies a live environment. Then it watches its builds, its path artifacts, cloudeko.yaml, and the values files, applies each change, and prints each plan, change, and log line. It runs until Ctrl+C or the end of the standard input, then stops and removes every workload process, and keeps the state.", generateHelp = true)
public final class DevCommand implements Command<CommandInvocation> {

  private static final long POLL_MILLISECONDS = 1000;

  @ParentCommand
  Cloudeko cloudeko;

  @Option(name = "env", defaultValue = "dev", description = "A live environment, one of the environments in cloudeko.yaml. Default: dev.")
  String environment;

  private final CountDownLatch ended = new CountDownLatch(1);
  private final Set<String> followed = ConcurrentHashMap.newKeySet();
  private WorkloadCleanup cleanup;
  private List<String> files;
  private String fingerprint;

  @Override
  public CommandResult execute(CommandInvocation invocation) {
    Thread.ofVirtual().start(() -> {
      try {
        System.in.transferTo(OutputStream.nullOutputStream());
      } catch (IOException e) {
        invocation.println("The standard input failed: " + e.getMessage());
      }
      ended.countDown();
    });
    cleanup = new WorkloadCleanup(invocation);
    Runtime.getRuntime().addShutdownHook(new Thread(cleanup));
    CommandResult result = cloudeko.connect(connection -> start(invocation, connection));
    if (result != CommandResult.SUCCESS) {
      return result;
    }
    Vertx vertx = Vertx.vertx();
    try {
      FileSet fileSet = FileSet.create(vertx);
      while (ended.getCount() > 0) {
        invocation.println("The project files changed: reading them again.");
        if (cloudeko.connect(connection -> watch(invocation, connection)) != CommandResult.SUCCESS) {
          invocation.println("The project is not applied. Change its files to try again.");
          awaitChange(fileSet);
        }
      }
    } finally {
      vertx.close().toCompletionStage().toCompletableFuture().join();
    }
    return CommandResult.SUCCESS;
  }

  private CommandResult start(CommandInvocation invocation, OrchestratorConnection connection) {
    connection.await(findLive(connection).stop());
    return watch(invocation, connection);
  }

  private CommandResult watch(CommandInvocation invocation, OrchestratorConnection connection) {
    FileSet fileSet = FileSet.create(connection.getVertx());
    files = connection.getProject().getFiles();
    fingerprint = connection.await(fileSet.fingerprint(cloudeko.getProjectFolder(), files));
    Environment live = findLive(connection);
    cleanup.watch(live);
    try {
      LogFollower follower = new LogFollower(invocation, live, cloudeko.getStyle(), followed);
      live.progressHandler(cloudeko.newProgressPrinter(invocation, connection));
      ApplyResult applied = connection.await(live.plan().update().compose(live::apply));
      invocation.println("Watching for changes. Ctrl+C stops every workload.");
      invocation.println("");
      live.progressHandler(progress -> {
        if (progress instanceof Progress.ApplyFinished finished) {
          follower.follow(finished.result());
        }
      });
      follower.follow(applied);
      awaitChange(fileSet);
      follower.stop();
    } finally {
      if (ended.getCount() == 0) {
        cleanup.run();
      }
      cleanup.release();
    }
    return CommandResult.SUCCESS;
  }

  private Environment findLive(OrchestratorConnection connection) {
    Environment live = connection.getApplication().environment(environment);
    if (live.getMode() != EnvironmentMode.LIVE) {
      throw new IllegalArgumentException("The environment " + environment + " is immutable, and cloudeko dev runs "
          + "only a live one.");
    }
    return live;
  }

  private void awaitChange(FileSet fileSet) {
    try {
      while (!ended.await(POLL_MILLISECONDS, TimeUnit.MILLISECONDS)) {
        String next = fileSet.fingerprint(cloudeko.getProjectFolder(), files).toCompletionStage()
            .toCompletableFuture().join();
        if (!next.equals(fingerprint)) {
          fingerprint = next;
          return;
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new CompletionException(e);
    }
  }
}
