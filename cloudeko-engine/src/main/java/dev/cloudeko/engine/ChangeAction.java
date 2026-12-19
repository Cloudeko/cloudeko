package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;

@VertxGen
public enum ChangeAction {
  CREATE,
  UPDATE,
  REPLACE,
  DELETE
}
