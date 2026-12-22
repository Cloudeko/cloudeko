package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.value.Reference;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public sealed interface ResolvedValue {

  Location location();

  Map<Reference<?>, Location> getReferences();

  record Constant(Object value, Location location) implements ResolvedValue {

    @Override
    public Map<Reference<?>, Location> getReferences() {
      return Map.of();
    }
  }

  record Read(Reference<?> reference, Location location) implements ResolvedValue {

    @Override
    public Map<Reference<?>, Location> getReferences() {
      Map<Reference<?>, Location> references = new LinkedHashMap<>();
      references.put(reference, location);
      return references;
    }
  }

  record Joined(List<ResolvedValue> parts, Location location) implements ResolvedValue {

    @Override
    public Map<Reference<?>, Location> getReferences() {
      Map<Reference<?>, Location> references = new LinkedHashMap<>();
      parts.forEach(part -> part.getReferences().forEach(references::putIfAbsent));
      return references;
    }
  }

  record Sequence(List<ResolvedValue> items, Location location) implements ResolvedValue {

    @Override
    public Map<Reference<?>, Location> getReferences() {
      Map<Reference<?>, Location> references = new LinkedHashMap<>();
      items.forEach(item -> item.getReferences().forEach(references::putIfAbsent));
      return references;
    }
  }

  record Mapping(Map<String, ResolvedValue> entries, Location location) implements ResolvedValue {

    @Override
    public Map<Reference<?>, Location> getReferences() {
      Map<Reference<?>, Location> references = new LinkedHashMap<>();
      entries.values().forEach(value -> value.getReferences().forEach(references::putIfAbsent));
      return references;
    }
  }
}
