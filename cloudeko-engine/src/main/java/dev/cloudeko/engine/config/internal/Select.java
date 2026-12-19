package dev.cloudeko.engine.config.internal;

import dev.cloudeko.engine.Target;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A value that differs by target. For a target it takes the value of the most specific entry that matches it, or the
 * default when none does.
 *
 * @param fallback the value of the {@code default} entry, or {@code null} when there is none
 */
public record Select(List<SelectEntry> entries, Node fallback, Location location) implements Node {

  @Override
  public Node resolve(Target target, String path) {
    List<SelectEntry> matches = entries.stream().filter(entry -> entry.when().matches(target)).toList();
    List<SelectEntry> winners = matches.stream().filter(entry -> matches.stream().noneMatch(other -> other.when()
        .isMoreSpecificThan(entry.when()))).toList();
    if (winners.size() > 1) {
      throw new ConfigException(location, path + " has two entries for the target " + target + ", at lines "
          + winners.get(0).when().location().line() + " and " + winners.get(1).when().location().line()
          + ", and neither is more specific.");
    }
    if (winners.isEmpty() && fallback == null) {
      throw new ConfigException(location, path + " has no entry for the target " + target + ", and no default.");
    }
    if (winners.isEmpty()) {
      return fallback.resolve(target, path);
    }
    return winners.getFirst().value().resolve(target, path);
  }

  @Override
  public void checkLabels(Map<String, Set<String>> labels) {
    entries.forEach(entry -> {
      entry.when().checkLabels(labels);
      entry.value().checkLabels(labels);
    });
    if (fallback != null) {
      fallback.checkLabels(labels);
    }
  }

  @Override
  public Object toJson() {
    throw new IllegalStateException("A select at " + location + " has no JSON before its resolution.");
  }
}
