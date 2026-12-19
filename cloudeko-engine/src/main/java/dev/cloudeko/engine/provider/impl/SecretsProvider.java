package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * Gives each secret the value that {@link SecretFile} keeps. A plan of a secret without a value fails.
 */
public final class SecretsProvider implements Provider {

  private final SecretFile file;

  public SecretsProvider(SecretFile file) {
    this.file = file;
  }

  @Override
  public Future<TypeSchema> getSchema() {
    return Future.succeededFuture(new SchemaFile("secrets").read());
  }

  @Override
  public Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys) {
    return readValue(address).map(attributes -> {
      if (prior == null) {
        return new PlannedChange(ChangeAction.CREATE, attributes);
      }
      return new PlannedChange(changedKeys.isEmpty() ? null : ChangeAction.UPDATE, attributes);
    });
  }

  @Override
  public Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys) {
    return readValue(address);
  }

  @Override
  public Future<JsonObject> read(String address, JsonObject prior) {
    return file.read(address.substring("secrets.".length())).map(value -> value == null ? null
        : new JsonObject().put(
            "value", value.toString()));
  }

  @Override
  public Future<Void> delete(String address, JsonObject prior) {
    return file.delete(address.substring("secrets.".length()));
  }

  private Future<JsonObject> readValue(String address) {
    String name = address.substring("secrets.".length());
    return file.read(name).compose(value -> value == null ? Future.failedFuture(new IllegalStateException(address
        + " has no value. Set one with cloudeko secret set " + name + "."))
        : Future.succeededFuture(new JsonObject()
            .put("value", value.toString())));
  }
}
