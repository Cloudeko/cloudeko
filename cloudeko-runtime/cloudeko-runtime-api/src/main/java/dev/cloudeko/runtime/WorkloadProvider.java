package dev.cloudeko.runtime;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.resource.Workload;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;

/**
 * The provider of {@code workloads}, which also shows how each workload runs and what it writes.
 *
 * @param <K> the keys of a workload
 * @param <A> the attributes of a workload
 */
public interface WorkloadProvider<K, A> extends Provider<Workload, K, A> {

  /**
   * Reads how a workload runs.
   *
   * @param attributes the attributes of the workload in the state, or {@code null} when the state has none
   */
  Future<WorkloadStatus> status(ResourceAddress address, A attributes);

  /**
   * Reads the output of a workload, one line at a time, in the order that the workload wrote them. Setting the handler
   * of the stream to {@code null} closes the stream, and no more lines are read.
   *
   * @return a future that completes with the stream of lines, or fails when the request names no stream or the
   * workload has not run
   */
  Future<ReadStream<LogLine>> logging(LoggingRequest request);
}
