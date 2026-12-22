package dev.cloudeko.orchestrator.evaluation;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.value.AttributeReference;
import dev.cloudeko.model.value.Reference;
import dev.cloudeko.model.value.SelfReference;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.VariableReference;

final class ReferenceCheck {

  private final Project project;

  ReferenceCheck(Project project) {
    this.project = project;
  }

  void check(Reference<?> reference, Resource self, Location location) {
    String problem = switch (reference) {
      case VariableReference variable when !project.getVariables().containsKey(variable.name()) -> "the variable "
          + variable.name() + " is not declared in variables.";
      case TargetReference target when !target.label().equals("env") && !project.getLabels().containsKey(target
          .label()) ->
        "the label " + target.label() + " is not declared in labels.";
      case SelfReference<?> _ when self == null -> "self is only in the keys of a resource.";
      case SelfReference<?> attribute when !self.getAttributes().containsKey(attribute.attribute()) -> self
          .getSection() + " has no attribute " + attribute.attribute() + ".";
      case AttributeReference<?> attribute -> checkAttribute(attribute);
      default -> null;
    };
    if (problem != null) {
      throw new ProjectException(location, "${" + reference + "}: " + problem);
    }
  }

  private String checkAttribute(AttributeReference<?> attribute) {
    Resource read = project.getResources().get(attribute.getAddress());
    if (read == null) {
      return attribute.getAddress() + " does not exist.";
    }
    return read.getAttributes().containsKey(attribute.attribute()) ? null
        : attribute.getAddress().getSection() + " has no attribute " + attribute.attribute() + ".";
  }
}
