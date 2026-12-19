package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.PlanBuilder;
import dev.cloudeko.engine.plan.internal.PlanScope;
import io.vertx.core.Future;
import java.util.LinkedHashSet;
import java.util.Set;

final class PlanBuilderImpl implements PlanBuilder {

  private final EnvironmentImpl environment;
  private final Set<String> only = new LinkedHashSet<>();
  private final Set<String> replace = new LinkedHashSet<>();

  PlanBuilderImpl(EnvironmentImpl environment) {
    this.environment = environment;
  }

  @Override
  public PlanBuilder only(String address) {
    only.add(address);
    return this;
  }

  @Override
  public PlanBuilder replace(String address) {
    replace.add(address);
    return this;
  }

  @Override
  public Future<Plan> update() {
    return environment.update(new PlanScope(Set.copyOf(only), Set.copyOf(replace)));
  }

  @Override
  public Future<Plan> destroy() {
    if (!replace.isEmpty()) {
      return Future.failedFuture(new IllegalStateException("A destroy replaces nothing, and replace names "
          + String.join(", ", replace) + "."));
    }
    return environment.destroy(new PlanScope(Set.copyOf(only), Set.of()));
  }
}
