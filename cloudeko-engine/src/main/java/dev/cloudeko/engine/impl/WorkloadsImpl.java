package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.Workload;
import dev.cloudeko.engine.Workloads;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.store.internal.StateStore;
import dev.cloudeko.supervisor.api.v1.ProcessServiceGrpcClient;
import io.vertx.core.Future;
import java.util.List;

final class WorkloadsImpl implements Workloads {

  private final ProcessServiceGrpcClient supervisor;
  private final StateStore store;
  private final Config config;
  private final Target target;

  WorkloadsImpl(ProcessServiceGrpcClient supervisor, StateStore store, Config config, Target target) {
    this.supervisor = supervisor;
    this.store = store;
    this.config = config;
    this.target = target;
  }

  @Override
  public Future<List<Workload>> list() {
    return store.read().map(state -> state.resourcesByAddress().entrySet().stream().filter(entry -> entry.getValue()
        .section().equals("workloads")).map(
            entry -> (Workload) new WorkloadImpl(entry.getKey().substring(
                "workloads.".length()), supervisor, store, config.name()))
        .toList());
  }

  @Override
  public Workload get(String name) {
    Resource resource = config.resourcesByAddress().get("workloads." + name);
    if (resource == null || !resource.isCompatible(target)) {
      throw new IllegalArgumentException("workloads of cloudeko.yaml has no workload " + name + " for the target "
          + target + ".");
    }
    return new WorkloadImpl(name, supervisor, store, config.name());
  }
}
