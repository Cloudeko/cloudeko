package dev.cloudeko.cli.output;

import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.workload.LogLine;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.aesh.command.invocation.CommandInvocation;

public final class LogFollower {

  private static final int LINES = 100;

  private final CommandInvocation invocation;
  private final Environment environment;
  private final LogFormat format;
  private final Set<String> followed;
  private final Map<String, ReadStream<LogLine>> streamsByWorkload = new ConcurrentHashMap<>();
  private volatile boolean isStopped;

  public LogFollower(CommandInvocation invocation, Environment environment, TextStyle style, Set<String> followed) {
    this.invocation = invocation;
    this.environment = environment;
    this.format = new LogFormat(style);
    this.followed = followed;
  }

  public void follow(ApplyResult result) {
    Set<String> started = result.getChanges().stream().filter(change -> change.getAddress().getSection().equals(
        "workloads") && change.getAction() != ChangeAction.DELETE && change.getAction() != ChangeAction.UPDATE).map(
            change -> change.getAddress().getName())
        .collect(Collectors.toSet());
    environment.workloads().compose(workloads -> follow(workloads, started)).recover(failure -> {
      if (!isStopped) {
        invocation.println("The logs cannot be followed: " + failure.getMessage());
      }
      return Future.succeededFuture();
    });
  }

  public void stop() {
    isStopped = true;
    streamsByWorkload.values().forEach(stream -> stream.exceptionHandler(null).handler(null));
  }

  private Future<Void> follow(List<Workload> workloads, Set<String> started) {
    format.add(workloads.stream().map(Workload::getName).toList());
    List<Future<Void>> follows = new ArrayList<>();
    for (Workload workload : workloads) {
      String name = workload.getName();
      boolean isStarted = started.contains(name);
      if (isStarted || !streamsByWorkload.containsKey(name)) {
        int lines = followed.add(name) || isStarted ? LINES : 0;
        follows.add(new LogTail(workload.logging()).follow(lines, this::print).compose(stream -> watch(name, stream)));
      }
    }
    return Future.all(follows).mapEmpty();
  }

  private void print(LogLine line) {
    if (!isStopped) {
      invocation.println(format.format(line));
    }
  }

  private Future<Void> watch(String workload, ReadStream<LogLine> stream) {
    ReadStream<LogLine> before = streamsByWorkload.put(workload, stream);
    if (before != null) {
      before.handler(null);
    }
    if (isStopped) {
      stream.handler(null);
      return Future.succeededFuture();
    }
    stream.exceptionHandler(failure -> {
      if (!isStopped) {
        invocation.println("The logs of " + workload + " stopped: " + failure.getMessage());
      }
    }).resume();
    return Future.succeededFuture();
  }
}
