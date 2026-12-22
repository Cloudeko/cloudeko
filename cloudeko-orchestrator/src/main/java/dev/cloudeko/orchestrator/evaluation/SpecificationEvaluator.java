package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.runtime.KeyReader;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class SpecificationEvaluator implements KeyReader {

  private static final String UNKNOWN = "(known after apply)";

  private final Resource resource;
  private final TargetResolver resolver;
  private final ValueEvaluator values;
  private final Function<AttributeReference<?>, Evaluation> attributes;
  private final Function<ResolvedValue, Map<String, String>> contentDigestReader;
  private final KeyDigest digest;
  private final JsonObject shown = new JsonObject(new LinkedHashMap<>());
  private final Set<String> unknownKeys = new LinkedHashSet<>();
  private final Map<String, String> digests = new LinkedHashMap<>();
  private final Map<String, Map<String, String>> contentDigests = new LinkedHashMap<>();

  SpecificationEvaluator(Resource resource, TargetResolver resolver, ValueEvaluator values,
      Function<AttributeReference<?>, Evaluation> attributes,
      Function<ResolvedValue, Map<String, String>> contentDigestReader, KeyDigest digest) {
    this.resource = resource;
    this.resolver = resolver;
    this.values = values;
    this.attributes = attributes;
    this.contentDigestReader = contentDigestReader;
    this.digest = digest;
  }

  @Override
  public String text(String key, Value<String> value) {
    return (String) evaluate(key, value, ValueType.TEXT);
  }

  @Override
  public Integer integer(String key, Value<Integer> value) {
    return (Integer) evaluate(key, value, ValueType.INTEGER);
  }

  @Override
  @SuppressWarnings("unchecked")
  public List<String> textList(String key, Value<List<String>> value) {
    return (List<String>) evaluate(key, value, ValueType.TEXT_LIST);
  }

  @Override
  @SuppressWarnings("unchecked")
  public Map<String, String> textMap(String key, Value<Map<String, String>> value) {
    return (Map<String, String>) evaluate(key, value, ValueType.TEXT_MAP);
  }

  KeyEvaluation toEvaluation(Object keys) {
    return new KeyEvaluation(keys, shown, unknownKeys, digests, contentDigests);
  }

  private Object evaluate(String key, Value<?> value, ValueType type) {
    String path = resource.getAddress() + "." + key;
    if (value == null) {
      throw new ProjectException(resource.getLocation(), path + " has no value.");
    }
    if (shown.containsKey(key)) {
      throw new IllegalStateException("The type of " + resource.getSection() + " reads the key " + key + " twice.");
    }
    ResolvedValue resolved = resolver.resolve(value, path, resource);
    checkType(resolved, type, path);
    Map<String, String> read = contentDigestReader.apply(resolved);
    contentDigests.put(key, read);
    Evaluation evaluation = values.evaluate(resolved, resource, attributes);
    if (evaluation instanceof Evaluation.Known known && !read.containsValue(null)) {
      Object typed = convert(known.value(), type, path, resolved.location());
      shown.put(key, known.shown());
      if (digest != null) {
        digests.put(key, digest.digest(known.value(), read));
      }
      return typed;
    }
    unknownKeys.add(key);
    shown.put(key, evaluation instanceof Evaluation.Known known ? known.shown() : UNKNOWN);
    return null;
  }

  private void checkType(ResolvedValue resolved, ValueType type, String path) {
    switch (resolved) {
      case ResolvedValue.Read read when read.reference().getType() != type -> throw new ProjectException(read
          .location(),
          path + " must be " + type.getDescription() + ", and ${" + read.reference() + "} is " + read
              .reference().getType().getDescription() + ".");
      case ResolvedValue.Joined joined when type != ValueType.TEXT -> throw new ProjectException(joined.location(),
          path + " must be " + type.getDescription() + ", and it is text.");
      case ResolvedValue.Sequence items when type == ValueType.TEXT_LIST -> {
        for (int index = 0; index < items.items().size(); index++) {
          checkType(items.items().get(index), ValueType.TEXT, path + "[" + index + "]");
        }
      }
      case ResolvedValue.Mapping entries when type == ValueType.TEXT_MAP -> entries.entries().forEach((key,
          entry) -> checkType(entry, ValueType.TEXT, path + "." + key));
      default -> {
      }
    }
  }

  private Object convert(Object value, ValueType type, String path, Location location) {
    Object converted = switch (type) {
      case TEXT -> value instanceof String text ? text : null;
      case INTEGER -> toInteger(value);
      case TEXT_LIST -> toList(value);
      case TEXT_MAP -> toMap(value);
    };
    if (converted == null) {
      throw new ProjectException(location, path + " must be " + type.getDescription() + ".");
    }
    return converted;
  }

  private Integer toInteger(Object value) {
    return value instanceof Number number && number.longValue() == number.intValue() && !(value instanceof Double)
        ? number.intValue()
        : null;
  }

  private List<String> toList(Object value) {
    List<?> items = switch (value) {
      case JsonArray array -> array.getList();
      case List<?> list -> list;
      case null, default -> null;
    };
    return items != null && items.stream().allMatch(String.class::isInstance) ? items.stream()
        .map(this::textOrNull)
        .toList() : null;
  }

  private Map<String, Object> toMap(Object value) {
    Map<?, ?> entries = switch (value) {
      case JsonObject object -> object.getMap();
      case Map<?, ?> map -> map;
      case null, default -> null;
    };
    if (entries == null) {
      return null;
    }
    Map<String, Object> converted = new LinkedHashMap<>();
    entries.forEach((key, item) -> converted.put(String.valueOf(key), textOrNull(item)));
    return converted.containsValue(null) ? null : converted;
  }

  private String textOrNull(Object value) {
    return value instanceof String text ? text : null;
  }
}
