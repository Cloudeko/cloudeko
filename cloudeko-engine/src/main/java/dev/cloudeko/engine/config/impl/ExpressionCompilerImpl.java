package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.shaded.cel.common.CelAbstractSyntaxTree;
import dev.cloudeko.engine.shaded.cel.common.CelIssue;
import dev.cloudeko.engine.shaded.cel.common.CelValidationException;
import dev.cloudeko.engine.shaded.cel.common.types.CelType;
import dev.cloudeko.engine.shaded.cel.common.types.MapType;
import dev.cloudeko.engine.shaded.cel.common.types.SimpleType;
import dev.cloudeko.engine.shaded.cel.compiler.CelCompiler;
import dev.cloudeko.engine.shaded.cel.compiler.CelCompilerBuilder;
import dev.cloudeko.engine.shaded.cel.compiler.CelCompilerFactory;
import dev.cloudeko.engine.shaded.cel.runtime.CelEvaluationException;
import dev.cloudeko.engine.shaded.cel.runtime.CelRuntime;
import dev.cloudeko.engine.shaded.cel.runtime.CelRuntimeFactory;
import io.vertx.core.json.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Compiles against the JSON Schema of each section's attributes: an object whose properties are the attributes.
 */
public final class ExpressionCompilerImpl implements ExpressionCompiler {

  private final Config config;
  private final Map<String, JsonObject> schemas;
  private final CelCompiler compiler = CelCompilerFactory.standardCelCompilerBuilder().build();
  private final CelRuntime runtime = CelRuntimeFactory.standardCelRuntimeBuilder().build();

  public ExpressionCompilerImpl(Config config, Map<String, JsonObject> schemas) {
    this.config = config;
    this.schemas = schemas;
  }

  @Override
  public Expression compile(String text, Location location, String section) {
    List<String> literals = new ArrayList<>();
    List<Interpolation> interpolations = new ArrayList<>();
    int literalStart = 0;
    int open = text.indexOf("${");
    while (open >= 0) {
      ReferenceScanner scanner = new ReferenceScanner(text, open + 2, schemas.keySet());
      int close = scanner.scan();
      if (close < 0) {
        throw new ConfigException(location, text.substring(open) + " has no closing }.");
      }
      literals.add(text.substring(literalStart, open));
      interpolations.add(compileExpression(text.substring(open + 2, close), scanner, location, section));
      literalStart = close + 1;
      open = text.indexOf("${", literalStart);
    }
    literals.add(text.substring(literalStart));
    ExpressionImpl expression = new ExpressionImpl(literals, interpolations, location);
    if (!expression.isSingle()) {
      for (Interpolation interpolation : interpolations) {
        if (!interpolation.type().kind().isPrimitive()) {
          throw failure(location, interpolation.source(), "a value of type " + interpolation.type().name()
              + " cannot be put into text.");
        }
      }
    }
    return expression;
  }

  private Interpolation compileExpression(String source, ReferenceScanner scanner, Location location,
      String section) {
    if (source.isBlank()) {
      throw failure(location, source, "there is no expression.");
    }
    CelCompilerBuilder builder = compiler.toCompilerBuilder();
    scanner.getVariablesByReference().forEach((reference, variable) -> builder.addVar(variable, typeOf(reference,
        section, location, source)));
    try {
      CelAbstractSyntaxTree tree = builder.build().compile(scanner.getSource()).getAst();
      return new Interpolation(source, runtime.createProgram(tree), scanner.getVariablesByReference(), tree
          .getResultType());
    } catch (CelValidationException e) {
      throw failure(location, source, e.getErrors().stream().map(CelIssue::getMessage).collect(Collectors.joining(
          "; ")) + ".");
    } catch (CelEvaluationException e) {
      throw failure(location, source, e.getMessage() + ".");
    }
  }

  private CelType typeOf(Reference reference, String section, Location location, String source) {
    return switch (reference) {
      case Reference.VariableReference variable when !config.variables().containsKey(variable.name()) -> throw failure(
          location, source, "the variable " + variable.name() + " is not declared in variables.");
      case Reference.TargetReference target when !config.labels().containsKey(target.label()) -> throw failure(
          location, source, "the label " + target.label() + " is not declared in labels.");
      case Reference.VariableReference _,Reference.TargetReference _ -> SimpleType.STRING;
      case Reference.SelfReference _ when section == null -> throw failure(location, source,
          "self is only in the keys of a resource.");
      case Reference.SelfReference self -> attributeType(section, self.attribute(), location, source);
      case Reference.ResourceReference resource when !config.resourcesByAddress().containsKey(resource
          .address()) ->
        throw failure(location, source, resource.address() + " does not exist.");
      case Reference.ResourceReference resource -> attributeType(config.resourcesByAddress().get(resource
          .address()).section(), resource.attribute(), location, source);
    };
  }

  private CelType attributeType(String section, String attribute, Location location, String source) {
    JsonObject schema = schemas.get(section);
    if (schema == null) {
      throw failure(location, source, "the section " + section + " has no attributes.");
    }
    JsonObject attributeSchema = schema.getJsonObject("properties").getJsonObject(attribute);
    if (attributeSchema == null) {
      throw failure(location, source, section + " has no attribute " + attribute + ".");
    }
    return toType(attributeSchema);
  }

  private CelType toType(JsonObject schema) {
    return switch (schema.getString("type")) {
      case "string" -> SimpleType.STRING;
      case "integer" -> SimpleType.INT;
      case "object" -> MapType.create(SimpleType.STRING, toType(schema.getJsonObject("additionalProperties")));
      default -> throw new IllegalArgumentException("The schema " + schema.encode() + " has no CEL type.");
    };
  }

  private ConfigException failure(Location location, String source, String problem) {
    return new ConfigException(location, "${" + source + "}: " + problem);
  }
}
