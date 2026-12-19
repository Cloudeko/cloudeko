package dev.cloudeko.engine.provider.internal;

import io.vertx.core.Future;
import java.util.Map;

/**
 * The providers of the engine, one for each section they own.
 */
public interface ProviderRegistry {

  /**
   * Loads the schema of every provider. It fails when two providers own the same section.
   */
  Future<Void> connect();

  /**
   * @return each section's schema, empty before {@link #connect()}
   */
  Map<String, TypeSchema> getSchemas();

  /**
   * @throws IllegalArgumentException when no provider owns the section
   */
  TypeSchema getSchema(String section);

  /**
   * @throws IllegalArgumentException when no provider owns the section
   */
  Provider getProvider(String section);
}
