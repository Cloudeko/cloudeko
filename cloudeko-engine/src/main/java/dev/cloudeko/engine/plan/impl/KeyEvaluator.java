package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.config.internal.Resource;
import dev.cloudeko.engine.config.internal.Select;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.json.Json;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/**
 * The keys of the resources of one target, with the values file of its environment: the values of each resource's keys
 * from the attributes that are known.
 */
final class KeyEvaluator {

  private final Config config;
  private final ExpressionCompiler compiler;
  private final Map<String, TypeSchema> schemas;
  private final Target target;
  private final VariableValues variables;
  private final SecretKey digestKey;

  KeyEvaluator(Config config, ExpressionCompiler compiler, Map<String, TypeSchema> schemas, Target target,
      Map<String, Node> values, SecretKey digestKey) {
    this.config = config;
    this.compiler = compiler;
    this.schemas = schemas;
    this.target = target;
    this.variables = new VariableValues(config, compiler, target, values);
    this.digestKey = digestKey;
  }

  /**
   * Evaluates the keys of a resource.
   *
   * @param attributesByAddress the known attributes of each resource it refers to, and of itself for {@code self}
   */
  EvaluatedKeys evaluate(Resource resource, Map<String, JsonObject> attributesByAddress) {
    JsonObject keys = new JsonObject(new LinkedHashMap<>());
    JsonObject shown = new JsonObject(new LinkedHashMap<>());
    Set<String> unknownKeys = new LinkedHashSet<>();
    Map<String, String> digests = new LinkedHashMap<>();
    Node.Mapping resolved = resource.keys().resolve(target, resource.address()).asMapping(resource.address());
    resolved.entries().forEach((key, node) -> {
      Map<String, String> contentDigests = new TreeMap<>();
      findContents(node, resource, attributesByAddress, contentDigests);
      if (!contentDigests.containsValue(null) && evaluate(node, resource,
          attributesByAddress) instanceof Value.Known known) {
        keys.put(key, known.value());
        shown.put(key, known.shown());
        digests.put(key, digest(known.value(), contentDigests));
      } else {
        unknownKeys.add(key);
        shown.put(key, "(known after apply)");
      }
    });
    return new EvaluatedKeys(keys, shown, unknownKeys, digests);
  }

  /**
   * Finds the resources with content that a key refers to, those whose schema has a {@code digest} attribute, and puts
   * the digest of each, or {@code null} when it is not known yet.
   */
  private void findContents(Node node, Resource resource, Map<String, JsonObject> attributesByAddress,
      Map<String, String> contentDigests) {
    switch (node) {
      case Node.Scalar scalar -> compiler.compile(scalar.text(), scalar.location(), resource.section()).getReferences()
          .forEach(reference -> {
            if (reference instanceof Reference.ResourceReference other && schemas.get(config.resourcesByAddress().get(
                other.address()).section()).attributes().getJsonObject("properties").containsKey("digest")) {
              JsonObject attributes = attributesByAddress.get(other.address());
              contentDigests.put(other.address(), attributes == null ? null : attributes.getString("digest"));
            }
          });
      case Node.Sequence sequence -> sequence.items().forEach(item -> findContents(item, resource, attributesByAddress,
          contentDigests));
      case Node.Mapping mapping -> mapping.entries().values().forEach(value -> findContents(value, resource,
          attributesByAddress, contentDigests));
      case Select select -> throw new IllegalStateException("A select at " + select.location()
          + " is left after its resolution.");
    }
  }

  private Value evaluate(Node node, Resource resource, Map<String, JsonObject> attributesByAddress) {
    switch (node) {
      case Node.Scalar scalar -> {
        Expression expression = compiler.compile(scalar.text(), scalar.location(), resource.section());
        if (expression.isLiteral()) {
          return new Value.Known(scalar.value(), scalar.value(), false);
        }
        return variables.evaluate(expression, reference -> switch (reference) {
          case Reference.ResourceReference other -> readAttribute(other.address(), other.attribute(),
              attributesByAddress);
          case Reference.SelfReference self -> readAttribute(resource.address(), self.attribute(),
              attributesByAddress);
          default -> throw new IllegalStateException("A variable or a label reaches the attributes.");
        });
      }
      case Node.Sequence sequence -> {
        JsonArray values = new JsonArray();
        JsonArray shown = new JsonArray();
        boolean isSensitive = false;
        for (Node item : sequence.items()) {
          if (!(evaluate(item, resource, attributesByAddress) instanceof Value.Known known)) {
            return new Value.Unknown();
          }
          values.add(known.value());
          shown.add(known.shown());
          isSensitive = isSensitive || known.isSensitive();
        }
        return new Value.Known(values, shown, isSensitive);
      }
      case Node.Mapping mapping -> {
        JsonObject values = new JsonObject(new LinkedHashMap<>());
        JsonObject shown = new JsonObject(new LinkedHashMap<>());
        boolean isSensitive = false;
        for (Map.Entry<String, Node> entry : mapping.entries().entrySet()) {
          if (!(evaluate(entry.getValue(), resource, attributesByAddress) instanceof Value.Known known)) {
            return new Value.Unknown();
          }
          values.put(entry.getKey(), known.value());
          shown.put(entry.getKey(), known.shown());
          isSensitive = isSensitive || known.isSensitive();
        }
        return new Value.Known(values, shown, isSensitive);
      }
      case Select select -> throw new IllegalStateException("A select at " + select.location()
          + " is left after its resolution.");
    }
  }

  private Value readAttribute(String address, String attribute, Map<String, JsonObject> attributesByAddress) {
    JsonObject attributes = attributesByAddress.get(address);
    if (attributes == null || !attributes.containsKey(attribute)) {
      return new Value.Unknown();
    }
    Object value = toCel(attributes.getValue(attribute));
    boolean isSensitive = schemas.get(config.resourcesByAddress().get(address).section()).sensitive().contains(
        attribute);
    return new Value.Known(value, isSensitive ? TypeSchema.SENSITIVE : value, isSensitive);
  }

  private Object toCel(Object json) {
    return switch (json) {
      case Integer number -> number.longValue();
      case JsonObject object -> {
        Map<String, Object> map = new LinkedHashMap<>();
        object.forEach(entry -> map.put(entry.getKey(), toCel(entry.getValue())));
        yield map;
      }
      case JsonArray array -> array.stream().map(this::toCel).toList();
      default -> json;
    };
  }

  /**
   * @param contentDigests the digest of each resource with content that the value refers to
   * @return {@code hmac-sha256:} and the hex HMAC-SHA256 of the JSON of the value and of the digests, under the key of
   * the data folder
   */
  private String digest(Object value, Map<String, String> contentDigests) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(digestKey);
      mac.update(Json.encode(value).getBytes(StandardCharsets.UTF_8));
      contentDigests.forEach((address, digest) -> mac.update(("\n" + address + " " + digest).getBytes(
          StandardCharsets.UTF_8)));
      return "hmac-sha256:" + HexFormat.of().formatHex(mac.doFinal());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }
}
