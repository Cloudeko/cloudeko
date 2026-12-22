package dev.cloudeko.runtime;

import dev.cloudeko.model.value.Value;
import java.util.List;
import java.util.Map;

/**
 * Reads the key values of one resource for a {@link ResourceType}. Each call evaluates one key, checks that its value
 * has the type of the call, and keeps the digest of the key. Read each key at most once. When a project is only
 * checked, every value that is not a constant is unknown.
 */
public interface KeyReader {

  /**
   * @return the text, or {@code null} when it is unknown
   * @throws dev.cloudeko.model.ProjectException when the value is not text, or does not evaluate
   */
  String text(String key, Value<String> value);

  /**
   * @return the integer, or {@code null} when it is unknown
   * @throws dev.cloudeko.model.ProjectException when the value is not an integer, or does not evaluate
   */
  Integer integer(String key, Value<Integer> value);

  /**
   * @return the list, or {@code null} when an item is unknown
   * @throws dev.cloudeko.model.ProjectException when the value is not a list of text, or does not evaluate
   */
  List<String> textList(String key, Value<List<String>> value);

  /**
   * @return the map, in the order of its entries, or {@code null} when an entry is unknown
   * @throws dev.cloudeko.model.ProjectException when the value is not a map of text, or does not evaluate
   */
  Map<String, String> textMap(String key, Value<Map<String, String>> value);
}
