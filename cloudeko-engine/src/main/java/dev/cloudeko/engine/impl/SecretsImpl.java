package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.Secrets;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.provider.impl.SecretFile;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import java.util.List;

final class SecretsImpl implements Secrets {

  private final SecretFile file;
  private final Config config;

  SecretsImpl(SecretFile file, Config config) {
    this.file = file;
    this.config = config;
  }

  @Override
  public Future<List<String>> list() {
    return file.getNames();
  }

  @Override
  public Future<Void> set(String name, Buffer value) {
    if (!config.resourcesByAddress().containsKey("secrets." + name)) {
      throw new IllegalArgumentException("secrets of cloudeko.yaml has no secret " + name + ".");
    }
    return file.write(name, value);
  }

  @Override
  public Future<Void> delete(String name) {
    if (!config.resourcesByAddress().containsKey("secrets." + name)) {
      throw new IllegalArgumentException("secrets of cloudeko.yaml has no secret " + name + ".");
    }
    return file.delete(name);
  }
}
