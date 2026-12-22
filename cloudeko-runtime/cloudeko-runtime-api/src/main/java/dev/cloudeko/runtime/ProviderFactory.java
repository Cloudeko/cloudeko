package dev.cloudeko.runtime;

import dev.cloudeko.model.Resource;
import io.vertx.core.Vertx;

/**
 * A factory that creates the provider of one section for each environment. Factories are found with
 * {@link java.util.ServiceLoader}, and {@link #getType()} is read before any provider is created.
 */
public interface ProviderFactory<R extends Resource, K, A> {

  ResourceType<R, K, A> getType();

  Provider<R, K, A> create(Vertx vertx, ProviderOptions options);
}
