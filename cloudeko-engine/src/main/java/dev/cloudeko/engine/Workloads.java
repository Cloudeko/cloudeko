package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import java.util.List;

@VertxGen
public interface Workloads {

  /**
   * @return the workloads of the environment's state
   */
  Future<List<Workload>> list();

  /**
   * @throws IllegalArgumentException when the config has no workload of that name for the environment's target
   */
  Workload get(String name);
}
