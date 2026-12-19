package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.ConfigValidator;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.config.internal.Select;
import dev.cloudeko.engine.config.internal.VariableDefinition;
import io.vertx.core.Future;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.json.schema.Draft;
import io.vertx.json.schema.JsonSchemaOptions;
import io.vertx.json.schema.OutputFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Checks the keys of each resource against the JSON Schema of its section's keys. A section without one is an error.
 */
public final class ConfigValidatorImpl implements ConfigValidator {

  private final Config config;
  private final ExpressionCompiler compiler;
  private final Map<String, KeySchema> schemasBySection = new HashMap<>();

  public ConfigValidatorImpl(Config config, ExpressionCompiler compiler, Map<String, JsonObject> keySchemas) {
    this.config = config;
    this.compiler = compiler;
    JsonSchemaOptions options = new JsonSchemaOptions().setDraft(Draft.DRAFT202012).setBaseUri(
        "https://cloudeko.dev/").setOutputFormat(OutputFormat.Basic);
    keySchemas.forEach((section, schema) -> schemasBySection.put(section, new KeySchema(schema, options)));
  }

  @Override
  public Future<Void> validate(Target target, Map<String, Node> values) {
    try {
      for (Resource resource : config.resourcesByAddress().values()) {
        if (resource.isCompatible(target)) {
          validateKeys(resource, target);
        }
      }
      validateValues(target, values);
      return Future.succeededFuture();
    } catch (ConfigException e) {
      return Future.failedFuture(e);
    }
  }

  private void validateKeys(Resource resource, Target target) {
    KeySchema schema = schemasBySection.get(resource.section());
    if (schema == null) {
      throw new ConfigException(resource.location(), "the section " + resource.section()
          + " is not one the engine knows.");
    }
    Node keys = resource.keys().resolve(target, resource.address());
    Set<String> expressionPointers = new HashSet<>();
    Object json = toJson(keys, "", resource.section(), target, expressionPointers);
    schema.check(resource.address(), keys, json, expressionPointers);
  }

  private void validateValues(Target target, Map<String, Node> values) {
    values.forEach((name, value) -> {
      if (!config.variables().containsKey(name)) {
        throw new ConfigException(value.location(), "the variable " + name + " is not declared in variables.");
      }
      value.checkLabels(config.labels());
    });
    for (VariableDefinition variable : config.variables().values()) {
      String name = variable.name();
      Node value = values.containsKey(name) ? values.get(name) : variable.defaultValue();
      if (value == null) {
        throw new ConfigException(variable.location(), "the variable " + name
            + " has no default, and no value for the environment " + target.getLabels().get("env") + ".");
      }
      Node resolved = value.resolve(target, "var." + name);
      String text = resolved.asText("var." + name);
      Expression expression = compiler.compile(text, resolved.location(), null);
      if (!expression.isText()) {
        throw new ConfigException(resolved.location(), "var." + name + " is a string, and " + text + " is not.");
      }
      checkReferences(expression, resolved.location(), target);
    }
  }

  private Object toJson(Node node, String pointer, String section, Target target, Set<String> expressionPointers) {
    switch (node) {
      case Node.Scalar scalar -> {
        Expression expression = compiler.compile(scalar.text(), scalar.location(), section);
        checkReferences(expression, scalar.location(), target);
        if (expression.isLiteral()) {
          return scalar.value();
        }
        expressionPointers.add(pointer);
        return expression.getPlaceholder();
      }
      case Node.Sequence sequence -> {
        JsonArray array = new JsonArray();
        for (int index = 0; index < sequence.items().size(); index++) {
          array.add(toJson(sequence.items().get(index), pointer + "/" + index, section, target, expressionPointers));
        }
        return array;
      }
      case Node.Mapping mapping -> {
        JsonObject object = new JsonObject(new LinkedHashMap<>());
        mapping.entries().forEach((key, value) -> object.put(key, toJson(value, pointer + "/" + key.replace("~", "~0")
            .replace("/", "~1"), section, target, expressionPointers)));
        return object;
      }
      case Select select -> throw new IllegalStateException("A select at " + select.location()
          + " is left after its resolution.");
    }
  }

  private void checkReferences(Expression expression, Location location, Target target) {
    for (Reference reference : expression.getReferences()) {
      if (reference instanceof Reference.ResourceReference resource && !config.resourcesByAddress().get(resource
          .address()).isCompatible(target)) {
        throw new ConfigException(location, reference + " refers to " + resource.address()
            + ", which does not exist for the target " + target + ".");
      }
    }
  }
}
