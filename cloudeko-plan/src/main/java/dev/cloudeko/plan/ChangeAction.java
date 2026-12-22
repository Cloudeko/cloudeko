package dev.cloudeko.plan;

import io.vertx.codegen.annotations.VertxGen;

/**
 * What a plan does to one resource. {@code RESTART} starts a workload again with the same keys, because a resource it
 * depends on is replaced.
 */
@VertxGen
public enum ChangeAction {
  CREATE,
  UPDATE,
  REPLACE,
  RESTART,
  DELETE
}
