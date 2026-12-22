package dev.cloudeko.orchestrator;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.plan.Target;
import io.vertx.codegen.annotations.VertxGen;
import io.vertx.core.Future;
import java.util.List;

/**
 * The application that a project declares, after the orchestrator checked it.
 */
@VertxGen
public interface Application {

  String getName();

  String getVersion();

  List<Target> getTargets();

  /**
   * Checks that a provider owns each section that the project uses, then the selects, references, keys, and
   * variables of every environment on every target.
   *
   * @return a future that fails with the first error, which names the file, the line, and what is wrong
   */
  Future<Void> validate();

  /**
   * Returns an environment by its name.
   *
   * @param name the name of the environment, such as {@code dev}
   * @return the environment
   * @throws IllegalArgumentException when the project has no environment with this name
   */
  Environment environment(String name);

  /**
   * Lists the environments that {@code cloudeko.yaml} declares.
   *
   * @return every environment, in the order of {@code cloudeko.yaml}
   */
  List<Environment> environments();

  /**
   * Downloads each URL that a resource downloads, on every target and in every environment, and each URL only once.
   * It fails when the project folder is a bundle, and when a URL is known only after apply.
   *
   * @return the SHA-256 digest of each URL
   */
  Future<ArtifactLock> lock();
}
