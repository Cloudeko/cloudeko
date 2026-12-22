package dev.cloudeko.publishing;

import io.vertx.core.Future;

/**
 * A plugin of the bundle pipeline, found with {@link java.util.ServiceLoader}. Its module {@code provides} it, and
 * lists it in {@code META-INF/services} for the native image.
 */
public interface BundlePlugin {

  /**
   * @return the name of the plugin in errors and output
   */
  String getName();

  BundleStage getStage();

  /**
   * @return the order of the plugin within its stage, the lowest first
   */
  int getOrder();

  /**
   * Adds, replaces, or writes bundle entries.
   */
  Future<Void> apply(BundleContext context);
}
