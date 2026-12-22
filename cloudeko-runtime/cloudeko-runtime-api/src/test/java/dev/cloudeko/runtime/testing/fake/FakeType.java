package dev.cloudeko.runtime.testing.fake;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.runtime.KeyReader;
import dev.cloudeko.runtime.ResourceType;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FakeType implements ResourceType<Resource, JsonObject, JsonObject> {

  private final ResourceType<?, ?, ?> type;

  public FakeType(ResourceType<?, ?, ?> type) {
    this.type = type;
  }

  @Override
  public String getSection() {
    return type.getSection();
  }

  @Override
  @SuppressWarnings("unchecked")
  public Class<Resource> getResourceClass() {
    return (Class<Resource>) type.getResourceClass();
  }

  @Override
  public Set<String> getSensitive() {
    return type.getSensitive();
  }

  @Override
  public JsonObject specify(Resource resource, KeyReader reader) {
    JsonObject keys = new JsonObject();
    specify(type, resource, new RecordingKeyReader(reader, keys));
    return keys;
  }

  @Override
  public JsonObject attributesFromJson(JsonObject json) {
    return json;
  }

  @Override
  public JsonObject toJson(JsonObject attributes) {
    return attributes;
  }

  private <R extends Resource> void specify(ResourceType<R, ?, ?> real, Resource resource,
      KeyReader reader) {
    real.specify(real.getResourceClass().cast(resource), reader);
  }

  private record RecordingKeyReader(KeyReader reader, JsonObject keys) implements KeyReader {

    @Override
    public String text(String key, Value<String> value) {
      return record(key, reader.text(key, value));
    }

    @Override
    public Integer integer(String key, Value<Integer> value) {
      return record(key, reader.integer(key, value));
    }

    @Override
    public List<String> textList(String key, Value<List<String>> value) {
      List<String> evaluated = reader.textList(key, value);
      record(key, evaluated == null ? null : new JsonArray(evaluated));
      return evaluated;
    }

    @Override
    public Map<String, String> textMap(String key, Value<Map<String, String>> value) {
      Map<String, String> evaluated = reader.textMap(key, value);
      record(key, evaluated == null ? null : new JsonObject(new LinkedHashMap<String, Object>(evaluated)));
      return evaluated;
    }

    private <T> T record(String key, T evaluated) {
      if (evaluated != null) {
        keys.put(key, evaluated);
      }
      return evaluated;
    }
  }
}
