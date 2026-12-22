package dev.cloudeko.orchestrator;

import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.impl.OrchestratorImpl;
import dev.cloudeko.runtime.ProviderFactory;
import io.vertx.core.Deployable;
import java.util.ServiceLoader;

/**
 * The orchestrator of one application's {@link Project}, read from {@code cloudeko.yaml} or built in code.
 *
 * <p>
 * Deploying the orchestrator connects the providers of every environment, checks that a provider owns each section
 * that the project uses, and checks every environment for every target. The deployment fails with the first error,
 * which names the file, the line, and what is wrong. The
 * orchestrator finds its providers with {@link ServiceLoader}. Each module that {@code provides} a
 * {@link ProviderFactory} owns one section of the project. Undeploying the orchestrator stops the watch of every live
 * environment, and the workloads keep running in the supervisor.
 *
 * @apiNote An orchestrator that applies the {@code dev} environment of a project:
 *
 * <pre>{@code
 * Orchestrator orchestrator = Orchestrator.create(new OrchestratorOptions().setProjectFolder("weather")
 *     .setDataFolder("weather/.cloudeko")
 *     .setRuntimeFolder("/run/user/1000/cloudeko/5f1c2a9e")
 *     .setSupervisorSocket("/run/user/1000/cloudeko/5f1c2a9e/supervisor.sock")
 *     .setArtifactsSocket("/run/user/1000/cloudeko/5f1c2a9e/artifacts.sock")
 *     .setKmsSocket("/run/user/1000/cloudeko/5f1c2a9e/kms.sock"), project);
 * vertx.deployVerticle(orchestrator).await();
 * Environment dev = orchestrator.getApplication().environment("dev");
 * dev.apply(dev.plan().update().await()).await();
 * }</pre>
 */
public interface Orchestrator extends Deployable {

  /**
   * Creates an orchestrator for a project.
   *
   * @param options the folders and sockets, which are all required
   * @param project the project to orchestrate
   * @return the orchestrator, not deployed yet
   * @throws IllegalArgumentException when the project or an option is missing, naming the first one, or when a socket
   * path is longer than {@link dev.cloudeko.common.SocketPathLimit#BYTES}, naming the path
   */
  static Orchestrator create(OrchestratorOptions options, Project project) {
    return new OrchestratorImpl(options, project, ServiceLoader.load(ProviderFactory.class)
        .stream()
        .<ProviderFactory<?, ?, ?>> map(ServiceLoader.Provider::get)
        .toList());
  }

  /**
   * Returns the application of the project.
   *
   * @return the application
   * @throws IllegalStateException when the orchestrator is not deployed
   */
  Application getApplication();
}
