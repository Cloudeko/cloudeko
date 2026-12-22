package dev.cloudeko.it;

import dev.cloudeko.common.JsonFile;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Orchestrator;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Vertx;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;

public final class OrchestratorDeployer {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final Vertx vertx;
  private final List<String> deployments = new CopyOnWriteArrayList<>();

  public OrchestratorDeployer(Vertx vertx) {
    this.vertx = vertx;
  }

  public Vertx getVertx() {
    return vertx;
  }

  public OrchestratorOptions options(ProjectFolder project, ServiceDeployment services) {
    return new OrchestratorOptions().setProjectFolder(project.getFolder().toString())
        .setDataFolder(project.getDataFolder().toString())
        .setRuntimeFolder(project.getRuntimeFolder().toString())
        .setSupervisorSocket(services.getSupervisorSocket())
        .setArtifactsSocket(services.getArtifactsSocket())
        .setKmsSocket(services.getKmsSocket());
  }

  public Application deploy(ProjectFolder project, ServiceDeployment services) throws TimeoutException {
    return deploy(options(project, services));
  }

  public Application deploy(OrchestratorOptions options) throws TimeoutException {
    return deploy(options, ProjectReader.create(vertx).read(options.getProjectFolder()).await(TIMEOUT));
  }

  public Application deploy(OrchestratorOptions options, Project project) throws TimeoutException {
    Orchestrator orchestrator = Orchestrator.create(options, project);
    deployments.add(vertx.deployVerticle(orchestrator).await(TIMEOUT));
    return orchestrator.getApplication();
  }

  public ArtifactLock lock(ProjectFolder project, ServiceDeployment services) throws TimeoutException {
    OrchestratorOptions options = options(project, services);
    Project read = ProjectReader.create(vertx).read(options.getProjectFolder()).await(TIMEOUT);
    ArtifactLock lock = deploy(options, read).lock().await(TIMEOUT);
    JsonFile.create(vertx, project.getFolder().resolve("cloudeko.lock").toString()).write(lock.toJson()).await(
        TIMEOUT);
    return lock;
  }

  public void undeploy() throws TimeoutException {
    for (String deployment : deployments) {
      vertx.undeploy(deployment).await(TIMEOUT);
      deployments.remove(deployment);
    }
  }
}
