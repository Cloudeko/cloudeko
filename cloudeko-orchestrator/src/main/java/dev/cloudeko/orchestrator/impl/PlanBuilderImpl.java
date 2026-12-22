package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.PlanBuilder;
import dev.cloudeko.orchestrator.Progress;
import dev.cloudeko.orchestrator.graph.DestroyGraphBuilder;
import dev.cloudeko.orchestrator.graph.PlanGraphBuilder;
import dev.cloudeko.plan.PackageChange;
import dev.cloudeko.plan.Plan;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

final class PlanBuilderImpl implements PlanBuilder {

  private final GraphRunner runner;
  private final PackageInstaller installer;
  private final Set<ResourceAddress> only = new LinkedHashSet<>();
  private final Set<ResourceAddress> replace = new LinkedHashSet<>();
  private final List<Supplier<Future<PackageChange>>> packages = new ArrayList<>();
  private final List<Handler<Progress>> handlers = new ArrayList<>();
  private Set<ResourceAddress> needed;

  PlanBuilderImpl(GraphRunner runner, PackageInstaller installer) {
    this.runner = runner;
    this.installer = installer;
  }

  @Override
  public PlanBuilder only(ResourceAddress address) {
    only.add(address);
    return this;
  }

  @Override
  public PlanBuilder replace(ResourceAddress address) {
    replace.add(address);
    return this;
  }

  @Override
  public PlanBuilder install(String name, String version) {
    packages.add(() -> installer.install(name, version));
    return this;
  }

  @Override
  public PlanBuilder rollback(String name) {
    packages.add(() -> installer.rollback(name));
    return this;
  }

  @Override
  public PlanBuilder needed(List<ResourceAddress> addresses) {
    if (needed == null) {
      needed = new LinkedHashSet<>();
    }
    needed.addAll(addresses);
    return this;
  }

  @Override
  public PlanBuilder progressHandler(Handler<Progress> handler) {
    handlers.add(handler);
    return this;
  }

  @Override
  public Future<Plan> update() {
    List<Future<PackageChange>> resolved = packages.stream().map(Supplier::get).toList();
    return Future.all(resolved).compose(_ -> runner.plan(keys -> {
      PlanGraphBuilder builder = new PlanGraphBuilder(keys).replace(replace).only(only);
      return needed == null ? builder : builder.needed(needed);
    }, resolved.stream().map(Future::result).toList(), handlers));
  }

  @Override
  public Future<Plan> destroy() {
    if (!replace.isEmpty() || !packages.isEmpty()) {
      return Future.failedFuture(new IllegalStateException("A destroy plan cannot replace resources or install "
          + "packages, and this plan "
          + (packages.isEmpty() ? "replaces " + replace.stream().map(ResourceAddress::toString).collect(Collectors
              .joining(", ")) : "installs packages")
          + "."));
    }
    if (needed != null) {
      return Future.failedFuture(new IllegalStateException("A destroy plan cannot be limited to the resources that "
          + "other resources read, because it deletes every resource that depends on a deleted one."));
    }
    return runner.plan(keys -> new DestroyGraphBuilder(keys).only(only), List.of(), handlers);
  }
}
