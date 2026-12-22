package dev.cloudeko.orchestrator.impl;

import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Secret;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.runtime.SecretStore;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;

final class SecretImpl implements Secret {

  private final String name;
  private final Project project;
  private final Section section;

  SecretImpl(String name, Project project, Section section) {
    this.name = name;
    this.project = project;
    this.section = section;
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public Future<Void> set(Buffer value) {
    return findStore().compose(store -> store.write(name, value));
  }

  @Override
  public Future<Void> delete() {
    return findStore().compose(store -> store.delete(name));
  }

  private Future<SecretStore> findStore() {
    if (section == null || project.getResources().values().stream().noneMatch(resource -> resource.getSection()
        .equals("secrets") && resource.getAddress().getName().equals(name))) {
      return Future.failedFuture(new IllegalArgumentException("The project has no secret " + name + "."));
    }
    if (!(section.getProvider() instanceof SecretStore store)) {
      return Future.failedFuture(new IllegalStateException("The provider of secrets keeps no values."));
    }
    return Future.succeededFuture(store);
  }
}
