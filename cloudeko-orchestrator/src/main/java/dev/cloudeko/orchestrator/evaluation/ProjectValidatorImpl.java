package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.EnvironmentDefinition;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.VariableDefinition;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Reference;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.orchestrator.provider.Section;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import java.util.Map;

public final class ProjectValidatorImpl implements ProjectValidator {

  private final Project project;
  private final Map<String, Section> sections;

  public ProjectValidatorImpl(Project project, Map<String, Section> sections) {
    this.project = project;
    this.sections = sections;
  }

  @Override
  public Future<Void> validate(Target target) {
    EnvironmentDefinition environment = project.getEnvironments().get(target.getLabels().get("env"));
    if (environment == null) {
      return Future.failedFuture(new IllegalArgumentException("The target " + target + " names no environment of "
          + "the project."));
    }
    try {
      KeyEvaluator keys = new KeyEvaluatorImpl(project, sections, target, environment.values(), null);
      TargetResolver resolver = new TargetResolver(project, target);
      validateVariables(resolver, environment);
      for (Resource resource : project.getResources().values()) {
        if (resolver.isCompatible(resource)) {
          keys.evaluate(resource, Map.of());
          checkReferences(resolver.findReferences(resource), resolver);
        }
      }
      return Future.succeededFuture();
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
  }

  private void checkReferences(Map<Reference<?>, Location> references, TargetResolver resolver) {
    references.forEach((reference, location) -> {
      if (reference instanceof AttributeReference<?> attribute && project.getResources()
          .get(attribute.getAddress()) instanceof Resource read && !resolver.isCompatible(read)) {
        throw new ProjectException(location, reference + " refers to " + attribute.getAddress() + ", which does not "
            + "exist for the target " + resolver.getTarget() + ".");
      }
    });
  }

  private void validateVariables(TargetResolver resolver, EnvironmentDefinition environment) {
    for (VariableDefinition variable : project.getVariables().values()) {
      String name = variable.name();
      Value<?> value = environment.values().containsKey(name) ? environment.values().get(name)
          : variable.defaultValue();
      if (value == null) {
        throw new ProjectException(variable.location(), "the variable " + name + " has no default, and no value for "
            + "the environment " + environment.name() + ".");
      }
      ResolvedValue resolved = resolver.resolve(value, "var." + name, null);
      checkReferences(resolved.getReferences(), resolver);
      checkText(resolved, name);
    }
  }

  private void checkText(ResolvedValue resolved, String name) {
    if (resolved instanceof ResolvedValue.Read read && read.reference().getType() != ValueType.TEXT) {
      throw new ProjectException(read.location(), "var." + name + " is text, and ${" + read.reference() + "} is "
          + read.reference().getType().getDescription() + ".");
    }
    if (resolved instanceof ResolvedValue.Constant constant && !(constant.value() instanceof String)) {
      throw new ProjectException(resolved.location(), "var." + name + " must be text.");
    }
  }

}
