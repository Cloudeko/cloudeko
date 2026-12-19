package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.Application;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.LockResult;
import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.impl.ConfigReaderImpl;
import dev.cloudeko.engine.config.impl.ConfigValidatorImpl;
import dev.cloudeko.engine.config.impl.ExpressionCompilerImpl;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigReader;
import dev.cloudeko.engine.config.internal.ConfigValidator;
import dev.cloudeko.engine.config.internal.EnvironmentDefinition;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.plan.impl.DigestKeyFile;
import dev.cloudeko.engine.provider.internal.ProviderRegistry;
import dev.cloudeko.engine.provider.internal.ServiceClients;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ApplicationImpl implements Application {

  private final EngineOptions options;
  private final Config config;
  private final ServiceClients clients;
  private final Map<String, TypeSchema> schemas;
  private final ConfigReader reader;
  private final ExpressionCompiler compiler;
  private final ConfigValidator validator;
  private final DigestKeyFile digestKeyFile;
  private final Map<String, EnvironmentImpl> environments = new LinkedHashMap<>();

  ApplicationImpl(Vertx vertx, EngineOptions options, Config config, ServiceClients clients,
      Map<String, ProviderRegistry> registries) {
    this.options = options;
    this.config = config;
    this.clients = clients;
    this.schemas = registries.values().iterator().next().getSchemas();
    this.reader = new ConfigReaderImpl(vertx.fileSystem());
    this.digestKeyFile = new DigestKeyFile(vertx.fileSystem(), clients.keys(), options.getDataFolder());
    Map<String, JsonObject> attributeSchemas = new LinkedHashMap<>();
    Map<String, JsonObject> keySchemas = new LinkedHashMap<>();
    schemas.forEach((section, schema) -> {
      attributeSchemas.put(section, schema.attributes());
      keySchemas.put(section, schema.keys());
    });
    this.compiler = new ExpressionCompilerImpl(config, attributeSchemas);
    this.validator = new ConfigValidatorImpl(config, compiler, keySchemas);
    String os = System.getProperty("os.name").toLowerCase();
    String arch = System.getProperty("os.arch");
    Target machine = new Target().addLabel("os", os.startsWith("windows") ? "windows" : os).addLabel("arch", switch (arch) {
      case "amd64", "x86_64" -> "x64";
      case "aarch64" -> "arm64";
      default -> arch;
    });
    for (EnvironmentDefinition definition : config.environments().values()) {
      environments.put(definition.name(), new EnvironmentImpl(vertx, this, definition, machine, registries.get(
          definition.name())));
    }
  }

  @Override
  public String getName() {
    return config.name();
  }

  @Override
  public String getVersion() {
    return config.version();
  }

  @Override
  public List<Target> getTargets() {
    return config.targets().stream().map(Target::new).toList();
  }

  @Override
  public Future<Void> validate() {
    List<Future<Void>> validations = new ArrayList<>();
    for (EnvironmentDefinition environment : config.environments().values()) {
      validations.add(reader.readValues(options.getProjectFolder() + "/" + environment.values()).compose(
          values -> Future.all(config.targets().stream().map(target -> validator.validate(new Target(target)
              .addLabel("env", environment.name()), values)).toList()).mapEmpty()));
    }
    return Future.all(validations).mapEmpty();
  }

  @Override
  public JsonObject getSchema() {
    return new ApplicationSchema().toJson(schemas);
  }

  @Override
  public Future<LockResult> lock() {
    return Future.failedFuture(new UnsupportedOperationException("lock comes with cloudeko.lock, in a later step."));
  }

  @Override
  public Future<String> bundle(Target target, String folder) {
    return Future.failedFuture(new UnsupportedOperationException("bundle comes with the bundles, in a later step."));
  }

  @Override
  public Environment environment(String name) {
    EnvironmentImpl environment = environments.get(name);
    if (environment == null) {
      throw new IllegalArgumentException("environments of cloudeko.yaml has no environment " + name + ".");
    }
    return environment;
  }

  EngineOptions getOptions() {
    return options;
  }

  Config getConfig() {
    return config;
  }

  ServiceClients getClients() {
    return clients;
  }

  ConfigReader getReader() {
    return reader;
  }

  ExpressionCompiler getCompiler() {
    return compiler;
  }

  ConfigValidator getValidator() {
    return validator;
  }

  DigestKeyFile getDigestKeyFile() {
    return digestKeyFile;
  }
}
