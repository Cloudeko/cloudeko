package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;

@VertxGen
public interface Workload {

  String getName();

  Future<WorkloadStatus> status();

  /**
   * @return the workload's output, one line at a time, from the supervisor
   */
  Future<ReadStream<LogLine>> logs(LogOptions options);
}
