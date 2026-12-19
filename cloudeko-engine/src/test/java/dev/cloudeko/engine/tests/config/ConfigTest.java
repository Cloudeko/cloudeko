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
    JsonObject sections = new JsonObject("""
        {
          "artifacts": {
            "keys": {"type": "object", "additionalProperties": false, "properties": {
              "path": {"type": "string"},
              "url": {"type": "string"},
              "strip": {"type": "integer"},
              "unpack": {"type": "boolean"}
            }},
            "attributes": {"type": "object", "properties": {"dir": {"type": "string"}, "digest": {"type": "string"}}}
          },
          "builds": {
            "keys": {"type": "object", "additionalProperties": false, "properties": {
              "dir": {"type": "string"},
              "command": {"type": "array", "items": {"type": "string"}},
              "watch": {"type": "array", "items": {"type": "string"}},
              "output": {"type": "string"}
            }},
            "attributes": {"type": "object", "properties": {"output": {"type": "string"}, "digest": {"type": "string"}}}
          },
          "files": {
            "keys": {"type": "object", "additionalProperties": false, "required": ["content"], "properties": {
              "content": {"type": "string"}
            }},
            "attributes": {"type": "object", "properties": {"path": {"type": "string"}, "digest": {"type": "string"}}}
          },
          "secrets": {
            "keys": {"type": "object", "additionalProperties": false, "properties": {
              "description": {"type": "string"}
            }},
            "attributes": {"type": "object", "properties": {"value": {"type": "string"}}}
          },
          "workloads": {
            "keys": {"type": "object", "additionalProperties": false, "properties": {
              "run": {"enum": ["always", "once"]},
              "wait_for": {"type": "array", "items": {"type": "string"}},
              "command": {"type": "array", "items": {"type": "string"}},
              "dir": {"type": "string"},
              "env": {"type": "object", "additionalProperties": {"type": "string"}},
              "ports": {"type": "array", "items": {"oneOf": [
                {"type": "string"},
                {"type": "object", "required": ["name", "port"], "properties": {
                  "name": {"type": "string"}, "port": {"type": "integer"}
                }}
              ]}},
              "ready": {"type": "object"},
              "stop": {"type": "string"}
            }},
            "attributes": {"type": "object", "properties": {
              "url": {"type": "string"},
              "ports": {"type": "object", "additionalProperties": {"type": "integer"}},
              "data": {"type": "string"},
              "pid": {"type": "integer"},
              "exit": {"type": "integer"}
            }}
          }
        }
        """);
    return sections.fieldNames().stream().collect(Collectors.toMap(section -> section, section -> sections
        .getJsonObject(section).getJsonObject(kind)));
  }
}
