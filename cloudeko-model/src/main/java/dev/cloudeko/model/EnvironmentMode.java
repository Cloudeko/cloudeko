package dev.cloudeko.model;

import io.vertx.codegen.annotations.VertxGen;

/**
 * How an environment changes: the YAML key {@code mode}.
 */
@VertxGen
public enum EnvironmentMode {

  /**
   * Runs from the project folder, runs the builds, and applies changes to the files it watches without being asked.
   */
  LIVE,

  /**
   * Runs only from an unpacked bundle, never builds, and changes only on an explicit apply.
   */
  IMMUTABLE
}
