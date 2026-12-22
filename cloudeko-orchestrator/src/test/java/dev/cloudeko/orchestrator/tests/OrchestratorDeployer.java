package dev.cloudeko.orchestrator.tests;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Orchestrator;
import dev.cloudeko.orchestrator.OrchestratorOptions;
import dev.cloudeko.orchestrator.impl.OrchestratorImpl;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.testing.fake.FakeProvider;
import dev.cloudeko.runtime.testing.fake.FakeProviderFactory;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Vertx;
import java.time.Duration;
import java.util.List;
import java.util.ServiceLoader;
import java.util.concurrent.TimeoutException;

public final class OrchestratorDeployer {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final Vertx vertx;

  public OrchestratorDeployer(Vertx vertx) {
    this.vertx = vertx;
  }

  public Vertx getVertx() {
    return vertx;
  }

  public OrchestratorOptions options(ProjectFolder project) {
    return new OrchestratorOptions()
        .setProjectFolder(project.getFolder().toString())
        .setDataFolder(project.getDataFolder().toString())
        .setRuntimeFolder(project.getRuntimeFolder().toString())
        .setSupervisorSocket(project.getFolder().resolve("supervisor.sock").toString())
        .setArtifactsSocket(project.getFolder().resolve("artifacts.sock").toString())
        .setKmsSocket(project.getFolder().resolve("kms.sock").toString());
  }

  public Project read(ProjectFolder project) throws TimeoutException {
    return ProjectReader.create(vertx).read(project.getFolder().toString()).await(TIMEOUT);
  }

  public Application deploy(ProjectFolder project, List<FakeProvider> fakes) throws TimeoutException {
    return deploy(options(project), read(project), factories(fakes));
  }

  public Application deploy(ProjectFolder project, List<FakeProvider> fakes, Project code) throws TimeoutException {
    return deploy(options(project), code, factories(fakes));
  }

  public Application deployWith(ProjectFolder project, List<ProviderFactory<?, ?, ?>> factories) throws TimeoutException {
    return deploy(options(project), read(project), factories);
  }

  public Application deploy(OrchestratorOptions options, Project project, List<ProviderFactory<?, ?, ?>> factories)
      throws TimeoutException {
    Orchestrator orchestrator = new OrchestratorImpl(options, project, factories);
    vertx.deployVerticle(orchestrator).await(TIMEOUT);
    return orchestrator.getApplication();
  }

  ProviderFactory<?, ?, ?> factory(String section) {
    return ServiceLoader.load(ProviderFactory.class)
        .stream()
        .<ProviderFactory<?, ?, ?>> map(ServiceLoader.Provider::get)
        .filter(factory -> factory.getType().getSection().equals(section))
        .findFirst()
        .orElseThrow();
  }

  public List<ProviderFactory<?, ?, ?>> factories(List<FakeProvider> fakes) {
    return fakes.stream().<ProviderFactory<?, ?, ?>> map(FakeProviderFactory::new).toList();
  }
}
