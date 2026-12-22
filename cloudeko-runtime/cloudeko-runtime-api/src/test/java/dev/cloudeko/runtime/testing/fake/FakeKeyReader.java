package dev.cloudeko.runtime.testing.fake;

import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueMap;
import dev.cloudeko.runtime.KeyReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FakeKeyReader implements KeyReader {

  private final Map<String, Object> read = new LinkedHashMap<>();

  @Override
  public String text(String key, Value<String> value) {
    return read(key, value);
  }

  @Override
  public Integer integer(String key, Value<Integer> value) {
    return read(key, value);
  }

  @Override
  public List<String> textList(String key, Value<List<String>> value) {
    return read(key, value);
  }

  @Override
  public Map<String, String> textMap(String key, Value<Map<String, String>> value) {
    return read(key, value);
  }

  public Set<String> getKeys() {
    return read.keySet();
  }

  @SuppressWarnings("unchecked")
  private <T> T read(String key, Value<?> value) {
    if (value == null) {
      throw new IllegalArgumentException(key + " has no value.");
    }
    if (read.containsKey(key)) {
      throw new IllegalStateException("The key " + key + " is read twice.");
    }
    Object evaluated = evaluate(value);
    read.put(key, evaluated);
    return (T) evaluated;
  }

  private Object evaluate(Value<?> value) {
    return switch (value) {
      case Literal<?> literal -> literal.getValue();
      case Text text -> {
        StringBuilder joined = new StringBuilder();
        for (Value<?> part : text.getParts()) {
          Object evaluated = evaluate(part);
          if (evaluated == null) {
            yield null;
          }
          joined.append(evaluated);
        }
        yield joined.toString();
      }
      case ValueList<?> list -> {
        List<Object> items = new ArrayList<>();
        for (Value<?> item : list.getItems()) {
          Object evaluated = evaluate(item);
          if (evaluated == null) {
            yield null;
          }
          items.add(evaluated);
        }
        yield items;
      }
      case ValueMap<?> map -> {
        Map<String, Object> entries = new LinkedHashMap<>();
        for (Map.Entry<String, ? extends Value<?>> entry : map.getEntries().entrySet()) {
          Object evaluated = evaluate(entry.getValue());
          if (evaluated == null) {
            yield null;
          }
          entries.put(entry.getKey(), evaluated);
        }
        yield entries;
      }
      default -> null;
    };
  }
}
