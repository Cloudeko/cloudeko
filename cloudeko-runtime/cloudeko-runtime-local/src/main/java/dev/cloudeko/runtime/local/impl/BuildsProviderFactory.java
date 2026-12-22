package dev.cloudeko.runtime.local.impl;

import dev.cloudeko.model.resource.Build;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import dev.cloudeko.runtime.local.BuildType;
import io.vertx.core.Vertx;

public final class BuildsProviderFactory implements ProviderFactory<Build, BuildSpecification, BuildStatus> {

  @Override
  public BuildType getType() {
    return new BuildType();
  }

  @Override
  public BuildsProvider create(Vertx vertx, ProviderOptions options) {
    return new BuildsProvider(vertx, options.getProjectFolder(), options.getDataFolder(), options
        .getEnvironmentFolder(), options.isBundle());
  }
}
