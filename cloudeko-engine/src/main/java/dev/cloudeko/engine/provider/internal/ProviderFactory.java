package dev.cloudeko.engine.provider.internal;

import io.vertx.core.Vertx;
import java.util.List;

/**
 * Makes the providers of one environment of an application.
 */
public interface ProviderFactory {

  /**
   * @param application the name of the application, which names what the providers keep in the services
   * @param environment the name of the environment, which a workload reads
   */
  List<Provider> create(Vertx vertx, ServiceClients clients, String application, String environment);
}
