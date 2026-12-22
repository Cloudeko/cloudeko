package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Workload;
import dev.cloudeko.orchestrator.WorkloadLogging;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.orchestrator.state.ResourceState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.plan.Target;
import dev.cloudeko.runtime.LoggingRequest;
import dev.cloudeko.runtime.WorkloadProvider;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import dev.cloudeko.runtime.workload.WorkloadStatus;
import io.vertx.core.Future;
import io.vertx.core.streams.ReadStream;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

final class WorkloadImpl implements Workload {

  private final String name;
  private final Project project;
  private final Section section;
  private final StateStore store;
  private final Target target;
  private final WorkloadRunner runner;

  WorkloadImpl(String name, Project project, Section section, StateStore store, Target target,
      WorkloadRunner runner) {
    this.name = name;
    this.project = project;
    this.section = section;
    this.store = store;
    this.target = target;
    this.runner = runner;
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public Future<WorkloadStatus> status() {
    return store.read().compose(state -> {
      ResourceAddress address = findAddress(state);
      if (address == null) {
        return unknown();
      }
      if (!(section.getProvider() instanceof WorkloadProvider<?, ?> workloads)) {
        return Future.failedFuture(new IllegalStateException("The provider of workloads shows no status."));
      }
      return status(workloads, address, state.resourcesByAddress().get(address));
    });
  }

  @Override
  public WorkloadLogging logging() {
    return new WorkloadLoggingImpl(this);
  }

  @Override
  public Future<Void> start() {
    return find().compose(runner::start);
  }

  @Override
  public Future<Void> stop() {
    return find().compose(runner::stop);
  }

  @Override
  public Future<Void> restart() {
    return find().compose(runner::restart);
  }

  Future<ReadStream<LogLine>> logging(Set<LogStream> streams, int lastLines, boolean isFollowed) {
    return find().compose(address -> {
      if (!(section.getProvider() instanceof WorkloadProvider<?, ?> workloads)) {
        return Future.failedFuture(new IllegalStateException("The provider of workloads shows no logs."));
      }
      return workloads.logging(new LoggingRequest().setAddress(address)
          .setStreams(streams)
          .setLastLines(lastLines)
          .setFollowed(isFollowed));
    });
  }

  private Future<ResourceAddress> find() {
    return store.read().compose(state -> {
      ResourceAddress address = findAddress(state);
      return address == null ? unknown() : Future.succeededFuture(address);
    });
  }

  private ResourceAddress findAddress(State state) {
    if (section == null) {
      return null;
    }
    Stream<ResourceAddress> configured = project.getResources().values().stream().filter(resource -> resource.getSection()
        .equals("workloads")
        && (resource.getWhen() == null || resource.getWhen().matches(target.getLabels())))
        .map(Resource::getAddress);
    Stream<ResourceAddress> applied = state.resourcesByAddress().entrySet().stream().filter(entry -> entry.getValue().section()
        .equals("workloads")).map(Map.Entry::getKey);
    return Stream.concat(configured, applied).filter(address -> address.getName().equals(name))
        .findFirst().orElse(null);
  }

  private <T> Future<T> unknown() {
    return Future.failedFuture(new IllegalArgumentException("The project has no workload " + name
        + " for the target " + target + "."));
  }

  private <A> Future<WorkloadStatus> status(WorkloadProvider<?, A> workloads, ResourceAddress address,
      ResourceState resource) {
    return workloads.status(address, resource == null ? null
        : workloads.getType().attributesFromJson(resource.attributes()));
  }
}
