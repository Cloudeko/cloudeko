package dev.cloudeko.cli;

import dev.cloudeko.common.JsonFile;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Orchestrator;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.publishing.BundleManifest;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Future;
import io.vertx.core.Vertx;

public final class OrchestratorConnection implements AutoCloseable {

  private final Vertx vertx;
  private final OrchestratorOptions options;
  private final Project project;
  private final Application application;
  private final boolean isStaged;

  OrchestratorConnection(OrchestratorOptions options, String bundle) {
    vertx = Vertx.vertx();
    try {
      String folder = options.getProjectFolder();
      JsonFile manifest = JsonFile.create(vertx, folder + "/" + BundleManifest.FILE);
      isStaged = bundle != null && await(new BundleReplacement(vertx).replace(bundle, folder));
      boolean isBundle = await(manifest.read()) != null;
      project = await(ProjectReader.create(vertx).read(folder));
      this.options = new OrchestratorOptions(options.toJson()).setBundle(isBundle);
      Orchestrator orchestrator = Orchestrator.create(this.options, project);
      await(vertx.deployVerticle(orchestrator));
      application = orchestrator.getApplication();
    } catch (RuntimeException e) {
      await(vertx.close());
      throw e;
    }
  }

  public Application getApplication() {
    return application;
  }

  public Project getProject() {
    return project;
  }

  public OrchestratorOptions getOptions() {
    return options;
  }

  public boolean isStaged() {
    return isStaged;
  }

  public Vertx getVertx() {
    return vertx;
  }

  public <T> T await(Future<T> future) {
    return future.toCompletionStage().toCompletableFuture().join();
  }

  @Override
  public void close() {
    await(vertx.close());
  }
}
