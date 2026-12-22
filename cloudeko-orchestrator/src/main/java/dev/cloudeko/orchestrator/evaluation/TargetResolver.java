package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Reference;
import dev.cloudeko.model.value.Select;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.ValueMap;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.plan.Target;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TargetResolver {

  private final Target target;
  private final ReferenceCheck references;

  public TargetResolver(Project project, Target target) {
    this.target = target;
    this.references = new ReferenceCheck(project);
  }

  Target getTarget() {
    return target;
  }

  public boolean isCompatible(Resource resource) {
    return resource.getWhen() == null || resource.getWhen().matches(target.getLabels());
  }

  Map<Reference<?>, Location> findReferences(Resource resource) {
    Map<Reference<?>, Location> read = new LinkedHashMap<>();
    resource.getAnnotations().forEach(annotation -> annotation.getValues().forEach(value -> resolve(value, resource
        .getAddress().toString(), resource).getReferences().forEach(read::putIfAbsent)));
    return read;
  }

  public ResolvedValue resolve(Value<?> value, String path, Resource self) {
    return switch (value) {
      case Literal<?> literal -> resolve(literal.getValue(), literal.getLocation());
      case Reference<?> reference -> read(reference, self, null);
      case Text text when text.getParts().size() == 1 && text.getParts().getFirst() instanceof Reference<?> only ->
        read(only, self, text.getLocation());
      case Text text -> join(text, self);
      case ValueList<?> list -> {
        List<ResolvedValue> items = new ArrayList<>();
        list.getItems().forEach(item -> items.add(resolve(item, path + "[" + items.size() + "]", self)));
        yield new ResolvedValue.Sequence(items, list.getLocation());
      }
      case ValueMap<?> map -> {
        Map<String, ResolvedValue> entries = new LinkedHashMap<>();
        map.getEntries().forEach((key, entry) -> entries.put(key, resolve(entry, path + "." + key, self)));
        yield new ResolvedValue.Mapping(entries, map.getLocation());
      }
      case Select<?> select -> resolve(choose(select, path), path, self);
    };
  }

  private ResolvedValue read(Reference<?> reference, Resource self, Location location) {
    references.check(reference, self, location);
    return new ResolvedValue.Read(reference, location);
  }

  private ResolvedValue join(Text text, Resource self) {
    List<ResolvedValue> parts = new ArrayList<>();
    for (Value<?> part : text.getParts()) {
      ResolvedValue resolved = switch (part) {
        case Literal<?> literal when !(literal.getValue() instanceof List<?>) && !(literal
            .getValue() instanceof Map<?, ?>) ->
          new ResolvedValue.Constant(String.valueOf(literal.getValue()), text
              .getLocation());
        case Reference<?> reference when reference.getType() == ValueType.TEXT || reference
            .getType() == ValueType.INTEGER ->
          read(reference, self, text.getLocation());
        default -> throw new ProjectException(text.getLocation(), text + ": " + part + " is "
            + (part instanceof Reference<?> reference ? reference.getType().getDescription() : "not a text")
            + ", which cannot be put into text.");
      };
      parts.add(resolved);
    }
    return new ResolvedValue.Joined(parts, text.getLocation());
  }

  private ResolvedValue resolve(Object literal, Location location) {
    return switch (literal) {
      case List<?> list -> new ResolvedValue.Sequence(list.stream().map(item -> resolve(item, location)).toList(),
          location);
      case Map<?, ?> map -> {
        Map<String, ResolvedValue> entries = new LinkedHashMap<>();
        map.forEach((key, entry) -> entries.put(String.valueOf(key), resolve(entry, location)));
        yield new ResolvedValue.Mapping(entries, location);
      }
      default -> new ResolvedValue.Constant(literal, location);
    };
  }

  private Value<?> choose(Select<?> select, String path) {
    List<? extends Select.Entry<?>> matches = select.getEntries().stream().filter(entry -> entry.when().matches(target
        .getLabels())).toList();
    List<? extends Select.Entry<?>> winners = matches.stream().filter(entry -> matches.stream().noneMatch(
        other -> other.when().isMoreSpecificThan(entry.when()))).toList();
    if (winners.size() > 1) {
      throw new ProjectException(select.getLocation(), path + " has two entries for the target " + target + ", "
          + (winners.get(0).when().location() == null ? winners.get(0).when().labels() + " and " + winners.get(1)
              .when().labels()
              : "at lines " + winners.get(0).when().location().line() + " and " + winners.get(1)
                  .when().location().line())
          + ", and neither is more specific.");
    }
    if (winners.isEmpty() && select.getDefault() == null) {
      throw new ProjectException(select.getLocation(), path + " has no entry for the target " + target
          + ", and no default.");
    }
    return winners.isEmpty() ? select.getDefault() : winners.getFirst().value();
  }
}
