package dev.cloudeko.orchestrator;

import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.update.Package;
import io.vertx.codegen.annotations.Fluent;
import io.vertx.codegen.annotations.GenIgnore;
import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.List;
import java.util.Map;

/**
 * One environment of the application on this machine. Its target is the {@code os} and {@code arch} of this machine,
 * with {@code env} set to the environment's name.
 *
 * <p>
 * A {@link EnvironmentMode#LIVE} environment runs from the project folder and runs its builds. From its first apply
 * until the orchestrator is undeployed, it watches the files that its builds and path artifacts read. When one of
 * them changes, it plans and applies the resources that the change affects. An {@link EnvironmentMode#IMMUTABLE}
 * environment runs only from an unpacked bundle. It never builds, never watches, and changes only on an explicit
 * apply.
 */
@VertxGen
public interface Environment {

  String getName();

  EnvironmentMode getMode();

  Target getTarget();

  /**
   * @return the folder that the environment runs from: the project folder, or the unpacked bundle
   */
  String getFolder();

  /**
   * Returns a new plan builder. Each call starts a separate plan.
   *
   * @return the plan builder
   */
  PlanBuilder plan();

  /**
   * Applies the changes in a plan for this environment while it holds the state's lock, and writes the state after
   * each change. When a change was planned with unknown keys, the environment plans it again once the keys are known.
   * The apply fails:
   * <ul>
   * <li>when the serial of the state is not the plan's serial</li>
   * <li>when another apply holds the lock</li>
   * <li>when a key that the plan knew evaluates to another value</li>
   * <li>with the failure of the first resource that failed, which names the resource</li>
   * </ul>
   *
   * @param plan a plan for this environment
   * @return the changes that the apply made, in the order of the plan, and the serial of the state it wrote, or a
   * failure as listed above
   */
  Future<ApplyResult> apply(Plan plan);

  /**
   * Adds a handler that receives the {@link Progress} of every later plan and apply in the environment, including
   * those that a live environment runs when a file changes. Each handler receives every event, in the order they
   * happen. When a handler throws, the Vert.x context reports the exception, and the plan or apply continues.
   *
   * @param handler the handler
   * @return this environment
   */
  @Fluent
  @GenIgnore(GenIgnore.PERMITTED_TYPE)
  Environment progressHandler(Handler<Progress> handler);

  /**
   * Returns a workload by its name, without looking it up. Each call on the workload looks for the name in the project
   * for the environment's target, then in the state, and fails with an {@link IllegalArgumentException} when neither
   * has it.
   *
   * @param name the name of the workload, such as {@code weather} for {@code workloads.weather}
   * @return the workload
   */
  Workload workload(String name);

  /**
   * Lists the workloads in the environment's state.
   *
   * @return the workloads
   */
  Future<List<Workload>> workloads();

  /**
   * Returns a secret by its name, without looking it up. Each call on the secret looks for the name in the project,
   * and fails with an {@link IllegalArgumentException} when the project declares no secret with this name.
   *
   * @param name the name of the secret, such as {@code favourites-password} for {@code secrets.favourites-password}
   * @return the secret
   */
  Secret secret(String name);

  /**
   * Lists the secrets that have a value.
   *
   * @return the names of the secrets, never their values
   */
  Future<List<String>> secrets();

  /**
   * Reads the update feed of the project.
   *
   * @return each package in {@code updates}, with its versions and the version that the environment installed, or a
   * failure when the project has no {@code updates} or the signature of the feed does not match
   */
  Future<List<Package>> updates();

  /**
   * Finds the files that a resource in the state needs at run time. The provider of the resource's section finds
   * them, with the resource's keys evaluated from the state.
   *
   * @param address the address of the resource, such as {@code builds.weather-jar}
   * @return each path in a bundle, with the absolute path of the file or folder that goes there, or an empty map when
   * the provider finds no files, or a failure when the state does not have the resource or lacks an attribute that
   * one of its keys reads
   */
  Future<Map<String, String>> files(ResourceAddress address);

  /**
   * Starts the process of every workload in the state that is not running, as {@link Workload#start()} does, while it
   * holds the state's lock once. A workload starts after the workloads that it reads or lists in {@code wait_for}
   * started. Workloads that do not depend on each other start at the same time. It never plans and never writes the
   * state.
   *
   * @return a future that succeeds once each workload is ready, or has exited with 0 for {@code run: once}, or fails
   * with the first failure, after which no other workload starts
   */
  Future<Void> start();

  /**
   * Stops and removes the process of every workload in the state, and keeps the state. Each process stops within the
   * {@code stop} timeout of its workload. The next plan, or {@link #start()}, finds no process for those workloads and
   * starts them again.
   *
   * @return a future that succeeds once every process is gone, including processes that were already gone, or fails
   * after every process was asked to stop, with a failure that the workload provider returned
   */
  Future<Void> stop();
}
