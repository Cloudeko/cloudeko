package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Location;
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
import dev.cloudeko.plan.Target;
import io.vertx.core.json.JsonObject;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.SecretKey;

public final class KeyEvaluatorImpl implements KeyEvaluator {

  private final Project project;
  private final Map<String, Section> sections;
  private final TargetResolver resolver;
  private final ValueEvaluator values;
  private final KeyDigest digest;

  public KeyEvaluatorImpl(Project project, Map<String, Section> sections, Target target,
      Map<String, Value<?>> values, SecretKey digestKey) {
    this.project = project;
    this.sections = sections;
    this.resolver = new TargetResolver(project, target);
    this.values = new ValueEvaluator(project, resolver, values);
    this.digest = digestKey == null ? null : new KeyDigest(digestKey);
  }

  @Override
  public Target getTarget() {
    return resolver.getTarget();
  }

  @Override
  public boolean isCompatible(Resource resource) {
    return resolver.isCompatible(resource);
  }

  @Override
  public Map<ResourceAddress, Location> findDependencies(Resource resource) {
    Map<ResourceAddress, Location> dependencies = new LinkedHashMap<>();
    resolver.findReferences(resource).forEach((reference, location) -> read(reference).forEach(
        address -> dependencies.putIfAbsent(address, location)));
    return dependencies;
  }

  @Override
  public KeyEvaluation evaluate(Resource resource, Map<ResourceAddress, JsonObject> attributesByAddress) {
    Section section = sections.get(resource.getSection());
    if (section == null) {
      throw new ProjectException(resource.getLocation(), "no provider owns the section "
          + resource.getSection() + ".");
    }
    SpecificationEvaluator evaluator = new SpecificationEvaluator(resource, resolver, values,
        attribute -> readAttribute(attribute, attributesByAddress),
        value -> readContentDigests(value, attributesByAddress), digest);
    return evaluator.toEvaluation(section.specify(resource, evaluator));
  }

  private Iterable<ResourceAddress> read(Reference<?> reference) {
    return switch (reference) {
      case AttributeReference<?> attribute -> List.of(attribute.getAddress());
      case VariableReference variable -> values.findResources(variable, new HashSet<>());
      case TargetReference _,SelfReference<?> _ -> List.of();
    };
  }

  private Map<String, String> readContentDigests(ResolvedValue value,
      Map<ResourceAddress, JsonObject> attributesByAddress) {
    Map<String, String> contentDigests = new TreeMap<>();
    value.getReferences().keySet().forEach(reference -> read(reference).forEach(address -> {
      Resource read = project.getResources().get(address);
      if (read != null && read.getAttributes().containsKey("digest")) {
        JsonObject attributes = attributesByAddress.get(address);
        contentDigests.put(address.toString(), attributes == null ? null : attributes.getString("digest"));
      }
    }));
    return contentDigests;
  }

  private Evaluation readAttribute(AttributeReference<?> reference,
      Map<ResourceAddress, JsonObject> attributesByAddress) {
    JsonObject attributes = attributesByAddress.get(reference.getAddress());
    if (attributes == null || !attributes.containsKey(reference.attribute())) {
      return new Evaluation.Unknown();
    }
    Object value = attributes.getValue(reference.attribute());
    Section section = sections.get(reference.getAddress().getSection());
    boolean isSensitive = section != null && section.getSensitive().contains(reference.attribute());
    return new Evaluation.Known(value, isSensitive ? Section.SENSITIVE : value, isSensitive);
  }

}
