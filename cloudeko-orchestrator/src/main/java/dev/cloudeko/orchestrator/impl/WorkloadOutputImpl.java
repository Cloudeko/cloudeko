package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.orchestrator.WorkloadOutput;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

final class WorkloadOutputImpl implements WorkloadOutput {

  private final WorkloadImpl workload;
  private final Set<LogStream> streams;

  WorkloadOutputImpl(WorkloadImpl workload, Set<LogStream> streams) {
    this.workload = workload;
    this.streams = streams;
  }

  @Override
  public Future<List<LogLine>> last(int lines) {
    if (lines < 0) {
      return Future.failedFuture(new IllegalArgumentException("The number of last lines must be 0 or more, and is "
          + lines + "."));
    }
    return workload.logging(streams, lines, false).compose(stream -> stream.collect(Collectors.toList()));
  }

  @Override
  public Future<ReadStream<LogLine>> stream() {
    return workload.logging(streams, 0, true);
  }
}
