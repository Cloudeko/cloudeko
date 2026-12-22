package dev.cloudeko.orchestrator;

import dev.cloudeko.runtime.workload.LogLine;
import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;
import java.util.List;

/**
 * The lines that a workload wrote to standard output, standard error, or both, which the supervisor keeps. Each line
 * names its stream.
 */
@VertxGen
public interface WorkloadOutput {

  /**
   * Reads the last lines that the supervisor keeps, in the order that the workload wrote them.
   *
   * @param lines the number of lines, 0 or more
   * @return the lines, fewer when the supervisor keeps fewer, or a failure when {@code lines} is negative or the
   * workload has not run
   */
  Future<List<LogLine>> last(int lines);

  /**
   * Streams each line that the workload writes after the call, and none that it wrote before. The stream ends when
   * the workload's process ends, and does not follow a run that the supervisor starts again. Setting its handler to
   * {@code null} closes the stream.
   *
   * @return the stream, or a failure when the workload has not run
   */
  Future<ReadStream<LogLine>> stream();
}
