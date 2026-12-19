package dev.cloudeko.engine;

import dev.cloudeko.engine.impl.EngineImpl;
import dev.cloudeko.engine.provider.impl.ServiceProviders;
import io.vertx.core.Deployable;

/**
 * The engine of one application. Deployed like any verticle, it reads and checks {@code cloudeko.yaml} of the project
 * folder, compiles its expressions against the schemas of its providers, and checks every environment for every
 * target. Its deployment fails with the first error, which names the file, the line and what is wrong.
 *
 * <pre>{@code
 * Engine engine = Engine.create(new EngineOptions().setProjectFolder("weather").setDataFolder("weather/.cloudeko")
 *     .setSupervisorSocket(…).setArtifactsSocket(…).setKmsSocket(…));
 * vertx.deployVerticle(engine).await();
 * Plan plan = engine.getApplication().environment("dev").plan().update().await();
 * plan.apply().await();
 * }</pre>
 */
public interface Engine extends Deployable {

  /**
   * @return the engine, not deployed yet
   * @throws IllegalArgumentException naming the first option that is not set
   */
  static Engine create(EngineOptions options) {
    return new EngineImpl(options, new ServiceProviders(options));
  }

  /**
   * @throws IllegalStateException before the engine is deployed
   */
  Application getApplication();
}
