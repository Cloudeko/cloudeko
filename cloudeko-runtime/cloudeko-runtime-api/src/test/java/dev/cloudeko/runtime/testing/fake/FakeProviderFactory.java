package dev.cloudeko.runtime.testing.fake;

import dev.cloudeko.model.Resource;
import dev.cloudeko.runtime.Provider;
import dev.cloudeko.runtime.ProviderFactory;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.ResourceType;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;

public final class FakeProviderFactory implements ProviderFactory<Resource, JsonObject, JsonObject> {

  private final Provider<Resource, JsonObject, JsonObject> provider;

  public FakeProviderFactory(Provider<Resource, JsonObject, JsonObject> provider) {
    this.provider = provider;
  }

  @Override
  public ResourceType<Resource, JsonObject, JsonObject> getType() {
    return provider.getType();
  }

  @Override
  public Provider<Resource, JsonObject, JsonObject> create(Vertx vertx, ProviderOptions options) {
    return provider;
  }
}
