package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ProviderRegistryImpl implements ProviderRegistry {

  private final List<Provider> providers;
  private final Map<String, TypeSchema> schemasBySection = new LinkedHashMap<>();
  private final Map<String, Provider> providersBySection = new LinkedHashMap<>();

  public ProviderRegistryImpl(List<Provider> providers) {
    this.providers = providers;
  }

  @Override
  public Future<Void> connect() {
    return Future.all(providers.stream().map(Provider::getSchema).toList()).compose(schemas -> {
      for (int index = 0; index < providers.size(); index++) {
        TypeSchema schema = schemas.resultAt(index);
        if (schemasBySection.containsKey(schema.section())) {
          return Future.failedFuture(new IllegalStateException("Two providers own the section " + schema.section()
              + "."));
        }
        schemasBySection.put(schema.section(), schema);
        providersBySection.put(schema.section(), providers.get(index));
      }
      return Future.succeededFuture();
    });
  }

  @Override
  public Map<String, TypeSchema> getSchemas() {
    return schemasBySection;
  }

  @Override
  public TypeSchema getSchema(String section) {
    TypeSchema schema = schemasBySection.get(section);
    if (schema == null) {
      throw new IllegalArgumentException("No provider owns the section " + section + ".");
    }
    return schema;
  }

  @Override
  public Provider getProvider(String section) {
    Provider provider = providersBySection.get(section);
    if (provider == null) {
      throw new IllegalArgumentException("No provider owns the section " + section + ".");
    }
    return provider;
  }
}
