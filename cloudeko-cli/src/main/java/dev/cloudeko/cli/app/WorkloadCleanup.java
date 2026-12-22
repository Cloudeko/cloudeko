package dev.cloudeko.cli.app;

import dev.cloudeko.orchestrator.Environment;
import java.util.concurrent.CompletionException;
import org.aesh.command.invocation.CommandInvocation;

public final class WorkloadCleanup implements Runnable {

  private final CommandInvocation invocation;
  private Environment environment;
  private boolean isDone;

  public WorkloadCleanup(CommandInvocation invocation) {
    this.invocation = invocation;
  }

  public synchronized void watch(Environment environment) {
    this.environment = environment;
  }

  public synchronized void release() {
    environment = null;
  }

  @Override
  public synchronized void run() {
    if (isDone || environment == null) {
      return;
    }
    isDone = true;
    try {
      environment.stop().toCompletionStage().toCompletableFuture().join();
    } catch (CompletionException e) {
      invocation.println("The workloads did not stop: " + e.getCause().getMessage());
    }
  }
}
