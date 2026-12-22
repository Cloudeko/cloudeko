package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.PackageDefinition;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.UpdateDefinition;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.orchestrator.evaluation.KeyEvaluatorImpl;
import dev.cloudeko.orchestrator.provider.ProviderRegistry;
import dev.cloudeko.orchestrator.state.PackageState;
import dev.cloudeko.orchestrator.state.State;
import dev.cloudeko.orchestrator.state.StateStore;
import dev.cloudeko.plan.PackageChange;
import dev.cloudeko.plan.Target;
import dev.cloudeko.update.Package;
import dev.cloudeko.update.PackageVersion;
import dev.cloudeko.update.UpdateFeed;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class PackageInstaller {

  private final Vertx vertx;
  private final Project project;
  private final EnvironmentDefinition environment;
  private final ProviderRegistry registry;
  private final StateStore store;
  private final Target target;
  private final String machine;

  PackageInstaller(ApplicationInternal application, EnvironmentDefinition environment, ProviderRegistry registry,
      StateStore store, Target target) {
    this.vertx = application.getVertx();
    this.project = application.getProject();
    this.environment = environment;
    this.registry = registry;
    this.store = store;
    this.target = target;
    this.machine = application.getMachine().getName();
  }

  Future<List<Package>> list() {
    Future<State> state = store.read();
    Future<List<Package>> packages = state.compose(_ -> readFeed());
    return packages.map(read -> read.stream().map(listed -> listed.setInstalled(installed(state.result(), listed
        .getName()))).toList());
  }

  Future<PackageChange> install(String name, String version) {
    Future<PackageDefinition> definition = find(name);
    Future<State> state = definition.compose(_ -> store.read());
    Future<PackageVersion> listed = state.compose(_ -> readFeed()).compose(read -> findVersion(read, name, version));
    Future<String> digest = listed.compose(found -> found.getDigests().containsKey(machine) ? Future.succeededFuture(
        found.getDigests().get(machine))
        : Future.failedFuture(new IllegalArgumentException("The update feed lists "
            + "no file of " + name + " " + version + " for the target " + machine + ".")));
    return digest.compose(_ -> findUrl(definition.result(), version)).map(url -> new PackageChange().setName(name)
        .setVersion(version)
        .setPreviousVersion(installed(state.result(), name))
        .setUrl(url)
        .setDigest(digest.result()));
  }

  Future<PackageChange> rollback(String name) {
    return find(name).compose(_ -> store.read()).compose(state -> {
      PackageState installed = state.packagesByName().get(name);
      if (installed == null || installed.previous() == null) {
        return Future.failedFuture(new IllegalStateException("The environment keeps no version of " + name
            + " before the installed one, so there is nothing to roll back to."));
      }
      return Future.succeededFuture(installed.previous().toChange(name, installed.version()));
    });
  }

  private Future<List<Package>> readFeed() {
    if (project.getUpdates() == null) {
      return Future.failedFuture(new IllegalStateException("The project has no updates."));
    }
    return UpdateFeed.create(vertx, project.getUpdates()).read();
  }

  private Future<PackageDefinition> find(String name) {
    UpdateDefinition updates = project.getUpdates();
    if (updates == null) {
      return Future.failedFuture(new IllegalStateException("The project has no updates."));
    }
    PackageDefinition definition = updates.packages().get(name);
    if (definition == null) {
      return Future.failedFuture(new IllegalArgumentException("The updates of the project have no package " + name
          + "."));
    }
    return Future.succeededFuture(definition);
  }

  private Future<PackageVersion> findVersion(List<Package> packages, String name, String version) {
    PackageVersion found = packages.stream()
        .filter(listed -> listed.getName().equals(name))
        .map(listed -> listed.findVersion(version))
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
    return found == null ? Future.failedFuture(new IllegalArgumentException("The update feed lists no version "
        + version + " of " + name + ".")) : Future.succeededFuture(found);
  }

  private Future<String> findUrl(PackageDefinition definition, String version) {
    Resource artifact = project.getResources().get(definition.artifact());
    Map<String, Value<?>> values = new LinkedHashMap<>(environment.values());
    values.put(definition.variable(), new Literal<>(version));
    try {
      Object url = new KeyEvaluatorImpl(project, registry.getSections(), target, values, null).evaluate(artifact, Map
          .of()).shown().getValue("url");
      return url instanceof String known ? Future.succeededFuture(known)
          : Future.failedFuture(new IllegalStateException(definition.artifact() + " has a url that is known only "
              + "after apply, so the update cannot add it to cloudeko.lock."));
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
  }

  private String installed(State state, String name) {
    PackageState installed = state.packagesByName().get(name);
    return installed == null ? null : installed.version();
  }
}
