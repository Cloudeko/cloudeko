package dev.cloudeko.orchestrator;

import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;

/**
 * A workload of an environment, by its name. Starting, stopping, and restarting it never plans, never applies, and
 * never writes the state. Its process runs with the keys that the last apply gave it.
 */
@VertxGen
public interface Workload {

  String getName();

  /**
   * Returns the status of the workload's process, as the supervisor reports it.
   *
   * @return the status
   */
  Future<WorkloadStatus> status();

  /**
   * Returns the output that the workload writes to standard output and standard error, which the supervisor keeps.
   *
   * @return the output
   */
  WorkloadLogging logging();

  /**
   * Starts the workload's process with the keys in the state. It does nothing when the process runs, or when the
   * workload has {@code run: once} and its last run exited with 0. A workload with {@code run: always} has started
   * when its {@code ready} check passes within its timeout. A workload with {@code run: once} has started when it
   * exits with 0. The workloads that depend on it are not restarted. The start fails:
   * <ul>
   * <li>when the environment's state has no such workload</li>
   * <li>when one of its keys evaluates to another value than at the last apply</li>
   * <li>when another apply holds the state's lock</li>
   * <li>when the process does not start</li>
   * </ul>
   *
   * @return a future that completes when the workload has started, or a failure as listed above
   */
  Future<Void> start();

  /**
   * Stops and removes the workload's process within the {@code stop} timeout of the workload, and keeps the state.
   * It succeeds when no process runs, and when the state has no such workload. The workloads that depend on it keep
   * running.
   *
   * @return a future that completes when the process is gone
   */
  Future<Void> stop();

  /**
   * Stops the workload's process as {@link #stop()} does, then starts it again as {@link #start()} does, also when
   * the workload has {@code run: once}. The workloads that depend on it are not restarted.
   *
   * @return a future that completes when the workload has started, or fails as {@link #start()} does, before it stops
   * anything
   */
  Future<Void> restart();
}
