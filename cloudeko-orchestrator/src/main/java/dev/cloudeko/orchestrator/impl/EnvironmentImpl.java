package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.EnvironmentMode;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.Secret;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.DigestKeyFile;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.orchestrator.state.StateStoreImpl;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.KeyCipher;
import dev.cloudeko.runtime.SecretStore;
import dev.cloudeko.update.Package;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.List;
import java.util.Map;

final class EnvironmentImpl implements EnvironmentInternal {

  private final ApplicationImpl application;
  private final EnvironmentDefinition definition;
  private final Project project;
  private final ProviderRegistry registry;
  private final Target target;
  private final StateStore store;
  private final LiveWatcher watcher;
  private final GraphRunner runner;
  private final PackageInstaller installer;
  private final WorkloadRunner workloads;

  EnvironmentImpl(ApplicationImpl application, EnvironmentDefinition definition, ProviderRegistry registry) {
    this.application = application;
    this.definition = definition;
    this.project = application.getProject();
    this.registry = registry;
    this.target = new Target(application.getMachine()).addLabel("env", definition.name());
    String folder = application.getOptions().getDataFolder() + "/environments/" + definition.name();
    this.store = new StateStoreImpl(application.getVertx(), folder, project.getName(), project.getVersion(), target);
    KeyCipher cipher = registry.getSections().get("secrets") instanceof Section secrets && secrets
        .getProvider() instanceof KeyCipher found ? found : null;
    this.watcher = new LiveWatcher(application.getVertx(), this, definition.mode() == EnvironmentMode.LIVE);
    this.runner = new GraphRunner(application, definition, registry, store, new DigestKeyFile(application.getVertx(),
        cipher, folder), target, watcher);
    this.installer = new PackageInstaller(application, definition, registry, store, target);
    this.workloads = new WorkloadRunner(application, definition, registry, store, runner);
  }

  @Override
  public String getName() {
    return definition.name();
  }

  @Override
  public EnvironmentMode getMode() {
    return definition.mode();
  }

  @Override
  public Target getTarget() {
    return new Target(target);
  }

  @Override
  public String getFolder() {
    return application.getOptions().getProjectFolder();
  }

  @Override
  public PlanBuilder plan() {
    return new PlanBuilderImpl(runner, installer);
  }

  @Override
  public Future<ApplyResult> apply(Plan plan) {
    return runner.apply(plan);
  }

  @Override
  public Environment progressHandler(Handler<Progress> handler) {
    runner.addProgressHandler(handler);
    return this;
  }

  @Override
  public Workload workload(String name) {
    return new WorkloadImpl(name, project, registry.getSections().get("workloads"), store, target, workloads);
  }

  @Override
  public Future<List<Workload>> workloads() {
    return store.read()
        .map(state -> state.resourcesByAddress()
            .keySet()
            .stream()
            .filter(address -> address.getSection().equals("workloads"))
            .map(address -> workload(address.getName()))
            .toList());
  }

  @Override
  public Secret secret(String name) {
    return new SecretImpl(name, project, registry.getSections().get("secrets"));
  }

  @Override
  public Future<List<String>> secrets() {
    if (registry.getSections().get("secrets") instanceof Section section
        && section.getProvider() instanceof SecretStore secrets) {
      return secrets.getNames();
    }
    return Future.failedFuture(new IllegalStateException("The provider of secrets keeps no values."));
  }

  @Override
  public Future<List<Package>> updates() {
    return installer.list();
  }

  @Override
  public Future<Map<String, String>> files(ResourceAddress address) {
    Future<State> state = store.read();
    return state.compose(read -> runner.newKeys(read, List.of())).compose(keys -> new FileFinder(project, registry,
        keys).find(address, state.result()));
  }

  @Override
  public Future<Void> start() {
    return workloads.startAll();
  }

  @Override
  public Future<Void> stop() {
    if (!(registry.getSections().get("workloads") instanceof Section)) {
      return Future.succeededFuture();
    }
    return workloads.stopAll();
  }

  @Override
  public Future<Map<ResourceAddress, String>> fingerprints() {
    return runner.fingerprints();
  }

  @Override
  public OperationProgress progress() {
    return runner.progress(List.of());
  }

  Future<Void> stopWatching() {
    return watcher.stop();
  }
}
