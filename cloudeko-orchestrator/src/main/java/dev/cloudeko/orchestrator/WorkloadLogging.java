package dev.cloudeko.orchestrator;

import io.vertx.codegen.annotations.VertxGen;

/**
 * The output of a workload: the lines that it wrote to standard output and standard error, in the order it wrote
 * them.
 */
@VertxGen
public interface WorkloadLogging extends WorkloadOutput {

  /**
   * Returns the lines that the workload wrote to standard output only.
   *
   * @return the output
   */
  WorkloadOutput stdout();

  /**
   * Returns the lines that the workload wrote to standard error only.
   *
   * @return the output
   */
  WorkloadOutput stderr();
}
