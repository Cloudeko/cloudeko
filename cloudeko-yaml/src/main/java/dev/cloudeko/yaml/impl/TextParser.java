package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Reference;
import dev.cloudeko.model.value.SelfReference;
import dev.cloudeko.model.value.TargetReference;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import dev.cloudeko.model.value.ValueType;
import dev.cloudeko.model.value.VariableReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TextParser {

  private static final Pattern REFERENCE = Pattern.compile(
      "(var|target|self)\\.([A-Za-z][A-Za-z0-9_-]*)|([a-z]+)\\.([A-Za-z][A-Za-z0-9_-]*)\\.([A-Za-z][A-Za-z0-9_-]*)");

  private final Project project;
  private final Set<String> variables;

  TextParser(Project project, Set<String> variables) {
    this.project = project;
    this.variables = variables;
  }

  Text parse(String text, Location location, Resource self) {
    List<Value<?>> parts = new ArrayList<>();
    int literalStart = 0;
    int open = text.indexOf("${");
    while (open >= 0) {
      Location at = text.lastIndexOf('\n', open) < 0 ? new Location(location.file(), location.line(), location
          .column() + open) : location;
      int close = text.indexOf('}', open);
      if (close < 0) {
        throw new ProjectException(at, text.substring(open) + " has no closing }.");
      }
      if (open > literalStart) {
        parts.add(new Literal<>(text.substring(literalStart, open), location));
      }
      parts.add(toReference(text.substring(open + 2, close), at, self));
      literalStart = close + 1;
      open = text.indexOf("${", literalStart);
    }
    if (literalStart < text.length()) {
      parts.add(new Literal<>(text.substring(literalStart), location));
    }
    return new Text(parts, location);
  }

  private Reference<?> toReference(String source, Location location, Resource self) {
    Matcher matcher = REFERENCE.matcher(source);
    if (!matcher.matches()) {
      throw new ProjectException(location, "${" + source + "} is not one reference: a ${...} holds var.<NAME>, "
          + "target.<LABEL>, self.<ATTRIBUTE> or <SECTION>.<NAME>.<ATTRIBUTE>, and no operator or function.");
    }
    if (matcher.group(1) == null) {
      return toAttribute(new ResourceAddress(matcher.group(3), matcher.group(4)), matcher.group(5), source, location);
    }
    String name = matcher.group(2);
    return switch (matcher.group(1)) {
      case "var" -> toVariable(name, source, location);
      case "target" -> new TargetReference(name);
      default -> toSelf(self, name, source, location);
    };
  }

  private VariableReference toVariable(String name, String source, Location location) {
    if (!variables.contains(name)) {
      throw new ProjectException(location, "${" + source + "}: the variable " + name + " is not declared in "
          + "variables.");
    }
    return new VariableReference(name);
  }

  private SelfReference<?> toSelf(Resource self, String attribute, String source, Location location) {
    if (self == null) {
      throw new ProjectException(location, "${" + source + "}: self is only in the keys of a resource.");
    }
    return new SelfReference<>(attribute, attributeType(self, attribute, source, location));
  }

  private Reference<?> toAttribute(ResourceAddress address, String attribute, String source, Location location) {
    Resource resource = project.getResources().get(address);
    if (resource == null) {
      throw new ProjectException(location, "${" + source + "}: " + address + " does not exist.");
    }
    attributeType(resource, attribute, source, location);
    return resource.getAttribute(attribute);
  }

  private ValueType attributeType(Resource resource, String attribute, String source, Location location) {
    ValueType type = resource.getAttributes().get(attribute);
    if (type == null) {
      throw new ProjectException(location, "${" + source + "}: " + resource.getSection() + " has no attribute "
          + attribute + ".");
    }
    return type;
  }
}
