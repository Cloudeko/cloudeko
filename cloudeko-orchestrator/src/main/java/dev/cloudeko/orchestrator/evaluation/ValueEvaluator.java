package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Reference;
import dev.cloudeko.model.value.SelfReference;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.VariableReference;
import dev.cloudeko.orchestrator.provider.Section;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class ValueEvaluator {

  private final Project project;
  private final TargetResolver resolver;
  private final Map<String, Value<?>> values;

  ValueEvaluator(Project project, TargetResolver resolver, Map<String, Value<?>> values) {
    this.project = project;
    this.resolver = resolver;
    this.values = values;
  }

  Set<ResourceAddress> findResources(VariableReference variable, Set<VariableReference> visited) {
    Set<ResourceAddress> resources = new LinkedHashSet<>();
    if (!visited.add(variable)) {
      return resources;
    }
    for (Reference<?> read : resolve(variable).getReferences().keySet()) {
      switch (read) {
        case AttributeReference<?> attribute -> resources.add(attribute.getAddress());
        case VariableReference next -> resources.addAll(findResources(next, visited));
        case TargetReference _,SelfReference<?> _ -> {
        }
      }
    }
    return resources;
  }

  Evaluation evaluate(ResolvedValue value, Resource resource,
      Function<AttributeReference<?>, Evaluation> attributes) {
    return evaluate(value, resource, attributes, new HashSet<>());
  }

  private Evaluation evaluate(ResolvedValue value, Resource resource,
      Function<AttributeReference<?>, Evaluation> attributes, Set<VariableReference> evaluating) {
    return switch (value) {
      case ResolvedValue.Constant constant -> new Evaluation.Known(constant.value(), constant.value(), false);
      case ResolvedValue.Read read -> read(read, resource, attributes, evaluating);
      case ResolvedValue.Joined joined -> join(joined, resource, attributes, evaluating);
      case ResolvedValue.Sequence items -> {
        JsonArray array = new JsonArray();
        JsonArray shown = new JsonArray();
        boolean isSensitive = false;
        for (ResolvedValue item : items.items()) {
          if (!(evaluate(item, resource, attributes, evaluating) instanceof Evaluation.Known known)) {
            yield new Evaluation.Unknown();
          }
          array.add(known.value());
          shown.add(known.shown());
          isSensitive = isSensitive || known.isSensitive();
        }
        yield new Evaluation.Known(array, shown, isSensitive);
      }
      case ResolvedValue.Mapping entries -> {
        JsonObject object = new JsonObject(new LinkedHashMap<>());
        JsonObject shown = new JsonObject(new LinkedHashMap<>());
        boolean isSensitive = false;
        for (Map.Entry<String, ResolvedValue> entry : entries.entries().entrySet()) {
          if (!(evaluate(entry.getValue(), resource, attributes, evaluating) instanceof Evaluation.Known known)) {
            yield new Evaluation.Unknown();
          }
          object.put(entry.getKey(), known.value());
          shown.put(entry.getKey(), known.shown());
          isSensitive = isSensitive || known.isSensitive();
        }
        yield new Evaluation.Known(object, shown, isSensitive);
      }
    };
  }

  private Evaluation join(ResolvedValue.Joined joined, Resource resource,
      Function<AttributeReference<?>, Evaluation> attributes, Set<VariableReference> evaluating) {
    StringBuilder text = new StringBuilder();
    boolean isSensitive = false;
    for (ResolvedValue part : joined.parts()) {
      if (!(evaluate(part, resource, attributes, evaluating) instanceof Evaluation.Known known)) {
        return new Evaluation.Unknown();
      }
      text.append(known.value());
      isSensitive = isSensitive || known.isSensitive();
    }
    return new Evaluation.Known(text.toString(), isSensitive ? Section.SENSITIVE : text.toString(), isSensitive);
  }

  private Evaluation read(ResolvedValue.Read read, Resource resource,
      Function<AttributeReference<?>, Evaluation> attributes, Set<VariableReference> evaluating) {
    return switch (read.reference()) {
      case VariableReference variable -> {
        if (!evaluating.add(variable)) {
          throw new ProjectException(read.location(), variable + " refers to itself.");
        }
        Evaluation result = evaluate(resolve(variable), resource, attributes, evaluating);
        evaluating.remove(variable);
        yield result;
      }
      case TargetReference label -> {
        String labelValue = resolver.getTarget().getLabels().get(label.label());
        yield new Evaluation.Known(labelValue, labelValue, false);
      }
      case AttributeReference<?> attribute -> attributes.apply(attribute);
      case SelfReference<?> self -> attributes.apply(resource.getAttribute(self.attribute()));
    };
  }

  private ResolvedValue resolve(VariableReference variable) {
    return resolver.resolve(values.containsKey(variable.name()) ? values.get(variable.name())
        : project.getVariables().get(variable.name()).defaultValue(), variable.toString(), null);
  }
}
