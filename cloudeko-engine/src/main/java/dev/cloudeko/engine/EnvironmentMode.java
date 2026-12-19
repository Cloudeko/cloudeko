package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;

/**
 * How an environment changes, as its {@code mode} in {@code cloudeko.yaml} says.
 */
@VertxGen
public enum EnvironmentMode {

  /**
   * Runs from the project folder, runs the builds, and applies the changes of the files it watches by itself.
   */
  LIVE,

  /**
   * Runs from an unpacked bundle only, never builds, and changes only when an apply is asked for.
   */
  IMMUTABLE
}
