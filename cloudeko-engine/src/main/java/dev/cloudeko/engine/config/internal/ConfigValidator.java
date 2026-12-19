package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.Target;
import io.vertx.core.Future;
import java.util.Map;

/**
 * Checks the config for one target and the values of its environment.
 */
public interface ConfigValidator {

  /**
   * Resolves the selectors of every resource that exists for the target, checks its keys against the schema of its
   * section, and compiles every key. Then checks that the values name only variables, that every variable has a value,
   * and compiles each value as text.
   *
   * @param target each label's value, with {@code env}
   * @param values the values file of the environment
   * @return a future that fails with a {@link ConfigException} on the first error
   */
  Future<Void> validate(Target target, Map<String, Node> values);
}
