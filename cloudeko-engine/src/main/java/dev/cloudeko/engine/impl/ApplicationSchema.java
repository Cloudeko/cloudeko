package dev.cloudeko.engine.impl;

import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.Map;

/**
 * The JSON Schema of {@code cloudeko.yaml}: the engine's sections, and a section for each provider whose keys may each
 * be a {@code select}.
 */
final class ApplicationSchema {

  private static final String ENGINE_SECTIONS = """
      {
        "$schema": "https://json-schema.org/draft/2020-12/schema",
        "type": "object",
        "required": ["name", "version", "labels", "targets", "environments"],
        "additionalProperties": false,
        "properties": {
          "name": {"type": "string"},
          "version": {"type": "string"},
          "labels": {
            "type": "object",
            "additionalProperties": {"type": "array", "minItems": 1, "uniqueItems": true, "items": {"type": "string"}}
          },
          "targets": {
            "type": "array",
            "minItems": 1,
            "items": {"type": "object", "additionalProperties": {"type": "string"}}
          },
          "environments": {
            "type": "object",
            "minProperties": 1,
            "additionalProperties": {
              "type": "object",
              "required": ["mode", "values"],
              "additionalProperties": false,
              "properties": {"mode": {"enum": ["live", "immutable"]}, "values": {"type": "string"}}
            }
          },
          "variables": {
            "type": "object",
            "additionalProperties": {
              "type": "object",
              "required": ["type"],
              "additionalProperties": false,
              "properties": {"type": {"const": "string"}, "description": {"type": "string"}}
            }
          }
        },
        "$defs": {
          "selector": {
            "type": "object",
            "minProperties": 1,
            "additionalProperties": {"oneOf": [{"type": "string"}, {"type": "array", "items": {"type": "string"}}]}
          }
        }
      }
      """;

  JsonObject toJson(Map<String, TypeSchema> schemas) {
    JsonObject schema = new JsonObject(ENGINE_SECTIONS);
    JsonObject properties = schema.getJsonObject("properties");
    properties.getJsonObject("variables").getJsonObject("additionalProperties").getJsonObject("properties").put(
        "default", select(new JsonObject().put("type", "string")));
    schemas.forEach((section, type) -> {
      JsonObject keys = type.keys().copy();
      JsonObject keyProperties = keys.getJsonObject("properties");
      for (String key : new ArrayList<>(keyProperties.fieldNames())) {
        keyProperties.put(key, select(keyProperties.getValue(key)));
      }
      keyProperties.put("compatible_with", new JsonObject().put("$ref", "#/$defs/selector"));
      properties.put(section, new JsonObject().put("type", "object").put("additionalProperties", keys));
    });
    return schema;
  }

  /**
   * Returns a schema of a value or of a {@code select} of values.
   */
  private JsonObject select(Object value) {
    JsonObject entry = new JsonObject().put("type", "object").put("required", new JsonArray().add("when").add("value"))
        .put("additionalProperties", false).put("properties", new JsonObject().put("when", new JsonObject().put(
            "$ref", "#/$defs/selector")).put("value", value));
    JsonObject fallback = new JsonObject().put("type", "object").put("required", new JsonArray().add("default")).put(
        "additionalProperties", false).put("properties", new JsonObject().put("default", value));
    JsonObject select = new JsonObject().put("type", "object").put("required", new JsonArray().add("select")).put(
        "additionalProperties", false).put("properties",
            new JsonObject().put("select", new JsonObject().put("type",
                "array").put("minItems", 1).put("items", new JsonObject().put("oneOf",
                    new JsonArray().add(entry).add(
                        fallback)))));
    return new JsonObject().put("oneOf", new JsonArray().add(value).add(select));
  }
}
