package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.orchestrator.WorkloadLogging;
import dev.cloudeko.orchestrator.WorkloadOutput;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;
import java.util.List;
import java.util.Set;

final class WorkloadLoggingImpl implements WorkloadLogging {

  private final WorkloadImpl workload;
  private final WorkloadOutput both;

  WorkloadLoggingImpl(WorkloadImpl workload) {
    this.workload = workload;
    this.both = new WorkloadOutputImpl(workload, Set.of(LogStream.STDOUT, LogStream.STDERR));
  }

  @Override
  public Future<List<LogLine>> last(int lines) {
    return both.last(lines);
  }

  @Override
  public Future<ReadStream<LogLine>> stream() {
    return both.stream();
  }

  @Override
  public WorkloadOutput stdout() {
    return new WorkloadOutputImpl(workload, Set.of(LogStream.STDOUT));
  }

  @Override
  public WorkloadOutput stderr() {
    return new WorkloadOutputImpl(workload, Set.of(LogStream.STDERR));
  }
}
