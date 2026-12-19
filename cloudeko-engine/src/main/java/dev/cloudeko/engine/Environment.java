package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.streams.ReadStream;

/**
 * One environment of the application on this machine. Its target is the machine's {@code os} and {@code arch} with
 * {@code env} set to its name.
 *
 * <p>
 * A {@link EnvironmentMode#LIVE} environment runs from the project folder and runs its builds. From its first apply
 * until the engine is undeployed, it watches the files of its builds and path artifacts, and plans and applies what a
 * change reaches by itself. An {@link EnvironmentMode#IMMUTABLE} environment runs from an unpacked bundle only, never
 * builds and never watches, and changes only when an apply is asked for.
 */
@VertxGen
public interface Environment {

  String getName();

  EnvironmentMode getMode();

  Target getTarget();

  /**
   * @return the folder it runs from: the project folder when live, the unpacked bundle when immutable
   */
  String getFolder();

  /**
   * @return the bundle it runs from, or {@code null} when it is live
   */
  BundleInfo getBundle();

  /**
   * @return a new plan builder: each call starts a plan of its own
   */
  PlanBuilder plan();

  Workloads workloads();

  Secrets secrets();

  /**
   * @return every plan and apply of the environment, the ones it was asked for and its own
   */
  ReadStream<EnvironmentEvent> events();
}
