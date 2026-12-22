package dev.cloudeko.publishing.impl;

import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundlePipeline;
import dev.cloudeko.publishing.BundlePlugin;
import io.vertx.core.Future;
import java.util.Comparator;
import java.util.List;

public final class BundlePipelineImpl implements BundlePipeline {

  private final List<BundlePlugin> plugins;

  public BundlePipelineImpl(List<BundlePlugin> plugins) {
    this.plugins = plugins.stream()
        .sorted(Comparator.comparing(BundlePlugin::getStage).thenComparingInt(BundlePlugin::getOrder))
        .toList();
  }

  @Override
  public Future<Void> run(BundleContext context) {
    Future<Void> run = Future.succeededFuture();
    for (BundlePlugin plugin : plugins) {
      run = run.compose(_ -> apply(plugin, context));
    }
    return run;
  }

  private Future<Void> apply(BundlePlugin plugin, BundleContext context) {
    Future<Void> applied;
    try {
      applied = plugin.apply(context);
    } catch (RuntimeException e) {
      applied = Future.failedFuture(e);
    }
    return applied.recover(failure -> Future.failedFuture(new IllegalStateException("The bundle plugin " + plugin
        .getName() + " failed: " + failure.getMessage(), failure)));
  }
}
