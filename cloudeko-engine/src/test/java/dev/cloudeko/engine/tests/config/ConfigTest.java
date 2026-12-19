package dev.cloudeko.engine.tests.config;

import static org.assertj.core.api.Assertions.catchThrowableOfType;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.impl.ConfigReaderImpl;
import dev.cloudeko.engine.config.impl.ConfigValidatorImpl;
import dev.cloudeko.engine.config.impl.ExpressionCompilerImpl;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ConfigReader;
import dev.cloudeko.engine.config.internal.ConfigValidator;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.provider.impl.SchemaFile;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
public abstract class ConfigTest {

  protected static final Duration TIMEOUT = Duration.ofSeconds(30);

  protected static final String HEADER = """
      name: test
      version: 1.0.0
      labels:
        os: [linux, windows]
        arch: [x64, arm64]
      targets:
        - {os: linux, arch: x64}
        - {os: windows, arch: x64}
      environments:
        dev: {mode: live, values: dev.vars.yaml}
        production: {mode: immutable, values: production.vars.yaml}
      """;

  @TempDir
  protected Path folder;
  protected String file;
  protected String valuesFile;
  protected ConfigReader reader;

  @BeforeEach
  void createReader(Vertx vertx) {
    file = folder.resolve("cloudeko.yaml").toString();
    valuesFile = folder.resolve("production.vars.yaml").toString();
    reader = new ConfigReaderImpl(vertx.fileSystem());
  }

  protected Config read(String content) throws IOException, TimeoutException {
    Files.writeString(Path.of(file), content);
    return reader.read(file).await(TIMEOUT);
  }

  protected ConfigException readFailure(String content) {
    return catchThrowableOfType(ConfigException.class, () -> read(content));
  }

  protected Map<String, Node> readValues(String content) throws IOException, TimeoutException {
    Files.writeString(Path.of(valuesFile), content);
    return reader.readValues(valuesFile).await(TIMEOUT);
  }

  protected Target target(String os, String arch, String environment) {
    return new Target().addLabel("os", os).addLabel("arch", arch).addLabel("env", environment);
  }

  protected String at(int line, int column) {
    return file + ":" + line + ":" + column + ": ";
  }

  protected ExpressionCompiler compiler(Config config) {
    return new ExpressionCompilerImpl(config, schemas("attributes"));
  }

  protected ConfigValidator validator(Config config) {
    return new ConfigValidatorImpl(config, compiler(config), schemas("keys"));
  }

  private Map<String, JsonObject> schemas(String kind) {
    return Stream.of("artifacts", "builds", "files", "secrets", "workloads").map(section -> new SchemaFile(section)
        .read()).collect(Collectors.toMap(TypeSchema::section,
            schema -> kind.equals("keys") ? schema.keys()
                : schema.attributes()));
  }
}
