package dev.cloudeko.publishing.tests;

import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePlugin;
import dev.cloudeko.publishing.BundleStage;
import io.vertx.core.Future;
import java.util.function.Function;

record TestBundlePlugin(String name, BundleStage stage, int order, Function<BundleContext, Future<Void>> action)
    implements BundlePlugin {

  @Override
  public String getName() {
    return name;
  }

  @Override
  public BundleStage getStage() {
    return stage;
  }

  @Override
  public int getOrder() {
    return order;
  }

  @Override
  public Future<Void> apply(BundleContext context) {
    return action.apply(context);
  }
}
