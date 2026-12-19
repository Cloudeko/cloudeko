package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Node;
import io.vertx.core.json.JsonObject;
import io.vertx.json.schema.JsonSchema;
import io.vertx.json.schema.JsonSchemaOptions;
import io.vertx.json.schema.OutputUnit;
import io.vertx.json.schema.Validator;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The JSON Schema of a section's keys. A key whose value holds an expression is checked as a value of the
 * expression's type, and only its type is checked: any other rule, such as an enum, needs the value.
 */
final class KeySchema {

  private final Validator validator;

  KeySchema(JsonObject schema, JsonSchemaOptions options) {
    validator = Validator.create(JsonSchema.of(schema), options);
  }

  /**
   * Fails with a {@link ConfigException} at the deepest error that is a cause, when there is one.
   *
   * @param keys the resolved keys, to find where an error is
   * @param json the keys as JSON, with the placeholder of each expression in its place
   * @param expressionPointers the JSON pointer of each value that holds an expression
   */
  void check(String address, Node keys, Object json, Set<String> expressionPointers) {
    OutputUnit result = validator.validate(json);
    if (result.getValid()) {
      return;
    }
    List<OutputUnit> errors = result.getErrors();
    OutputUnit cause = errors.stream().filter(error -> isCause(error, errors, expressionPointers)).max(Comparator
        .comparingInt((OutputUnit error) -> error.getInstanceLocation().length()).thenComparingInt(error -> error
            .getKeywordLocation().length()))
        .orElse(null);
    if (cause == null) {
      return;
    }
    String pointer = cause.getInstanceLocation().substring(1);
    Node node = keys.find(pointer);
    String path = address + pointer.replaceAll("/(\\d+)(?=/|$)", "[$1]").replace('/', '.');
    String value = expressionPointers.contains(pointer) ? ((Node.Scalar) node).text() + ": " : "";
    throw new ConfigException(node.location(), path + ": " + value + cause.getError() + ".");
  }

  private boolean isCause(OutputUnit error, List<OutputUnit> errors, Set<String> expressionPointers) {
    String keyword = error.getKeywordLocation();
    String instance = error.getInstanceLocation();
    if (errors.stream().anyMatch(other -> other.getKeywordLocation().startsWith(keyword + "/"))) {
      return false;
    }
    if (keyword.endsWith("/additionalProperties") && errors.stream().anyMatch(other -> other.getInstanceLocation()
        .equals(instance)
        && other.getKeywordLocation().equals(keyword.substring(0, keyword.length()
            - "additionalProperties".length()) + "properties"))) {
      return false;
    }
    return !expressionPointers.contains(instance.substring(1)) || keyword.endsWith("/type") || keyword.endsWith(
        "/additionalProperties");
  }
}
