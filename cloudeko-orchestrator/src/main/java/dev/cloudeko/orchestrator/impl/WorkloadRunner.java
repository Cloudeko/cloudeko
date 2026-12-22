package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.runtime.DeleteRequest;
import io.vertx.core.Future;
import io.vertx.core.file.AsyncFile;
import io.vertx.core.json.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class WorkloadRunner {

  private final ApplicationInternal application;
  private final EnvironmentDefinition definition;
  private final Project project;
  private final ProviderRegistry registry;
  private final StateStore store;
  private final GraphRunner runner;

  WorkloadRunner(ApplicationInternal application, EnvironmentDefinition definition, ProviderRegistry registry,
      StateStore store, GraphRunner runner) {
    this.application = application;
    this.definition = definition;
    this.project = application.getProject();
    this.registry = registry;
    this.store = store;
    this.runner = runner;
  }

  Future<Void> startAll() {
    return locked(WorkloadStart::startAll);
  }

  Future<Void> stopAll() {
    return store.read()
        .compose(state -> Future.join(state.resourcesByAddress()
            .entrySet()
            .stream()
            .filter(entry -> entry.getValue().section().equals("workloads"))
            .map(entry -> delete(entry.getKey(), entry.getValue()))
            .toList()))
        .mapEmpty();
  }

  Future<Void> start(ResourceAddress address) {
    return locked(start -> start.start(address));
  }

  Future<Void> restart(ResourceAddress address) {
    return locked(start -> start.restart(address));
  }

  Future<Void> stop(ResourceAddress address) {
    return store.read().compose(state -> {
      ResourceState stored = state.resourcesByAddress().get(address);
      return stored == null ? Future.succeededFuture() : delete(address, stored);
    });
  }

  private Future<Void> delete(ResourceAddress address, ResourceState stored) {
    if (!(registry.getSections().get("workloads") instanceof Section workloads)) {
      return Future.failedFuture(new IllegalStateException("No provider runs the workloads."));
    }
    return workloads.delete(new DeleteRequest<JsonObject>().setAddress(address).setPrior(stored.attributes()));
  }

  private Future<Void> locked(Function<WorkloadStart, Future<Void>> operation) {
    Future<AsyncFile> lock = application.checkFolder(definition).compose(_ -> store.lock());
    Future<State> state = lock.compose(_ -> store.read());
    Future<Map<ResourceAddress, JsonObject>> current = state.compose(registry::read);
    return current.compose(_ -> runner.newKeys(state.result(), List.of()))
        .map(keys -> new WorkloadStart(definition.name(), project, registry, state.result(), current.result(), keys))
        .compose(operation)
        .eventually(() -> lock.succeeded() ? lock.result().close() : Future.succeededFuture());
  }
}
