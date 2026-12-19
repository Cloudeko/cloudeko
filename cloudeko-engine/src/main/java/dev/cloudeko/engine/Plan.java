package dev.cloudeko.engine;

import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import java.util.List;

@VertxGen
public interface Plan {

  /**
   * @return the changes, in the order they apply
   */
  List<Change> getChanges();

  boolean isEmpty();

  /**
   * Applies the changes in graph order, in parallel where the graph allows. Fails when the state changed since the
   * plan, or when another apply holds the state's lock.
   */
  Future<ApplyResult> apply();
}
