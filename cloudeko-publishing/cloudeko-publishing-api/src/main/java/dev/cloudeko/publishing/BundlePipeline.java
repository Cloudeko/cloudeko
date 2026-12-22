package dev.cloudeko.publishing;

import dev.cloudeko.publishing.impl.BundlePipelineImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.ServiceLoader;

/**
 * The bundle pipeline. It runs each {@link BundlePlugin} that {@link ServiceLoader} finds, sorted by stage and then by
 * order, one after another over one {@link BundleContext}.
 */
public interface BundlePipeline {

  static BundlePipeline create(Vertx vertx) {
    return new BundlePipelineImpl(ServiceLoader.load(BundlePlugin.class).stream().map(ServiceLoader.Provider::get)
        .toList());
  }

  /**
   * Runs each plugin over the context, and stops at the first plugin that fails.
   *
   * @return a future that completes when every plugin has run, or fails with an {@link IllegalStateException} that
   * names the plugin that failed
   */
  Future<Void> run(BundleContext context);
}
