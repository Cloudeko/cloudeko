package dev.cloudeko.runtime.workload;

import io.vertx.codegen.annotations.VertxGen;

@VertxGen
public enum WorkloadState {
  STARTING,
  READY,
  RUNNING,
  SUCCEEDED,
  FAILED,
  STOPPED
}
