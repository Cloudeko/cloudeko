package dev.cloudeko.engine.plan.impl;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.config.internal.Config;
import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.ExpressionCompiler;
import dev.cloudeko.engine.config.internal.Node;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The variables of one environment and target: each one's value from the values file, or its default. A checked
 * config gives every variable one of them.
 */
final class VariableValues {

  private final Config config;
  private final ExpressionCompiler compiler;
  private final Target target;
  private final Map<String, Node> values;

  VariableValues(Config config, ExpressionCompiler compiler, Target target, Map<String, Node> values) {
    this.config = config;
    this.compiler = compiler;
    this.target = target;
    this.values = values;
  }

  /**
   * Returns the resources that a variable refers to, through the variables it refers to.
   *
   * @param visited the variables already followed
   */
  Set<String> findResources(String name, Set<String> visited) {
    Set<String> resources = new LinkedHashSet<>();
    if (!visited.add(name)) {
      return resources;
    }
    Node value = (values.containsKey(name) ? values.get(name) : config.variables().get(name).defaultValue()).resolve(
        target, "var." + name);
    Expression expression = compiler.compile(value.asText("var." + name), value.location(), null);
    for (Reference reference : expression.getReferences()) {
      switch (reference) {
        case Reference.ResourceReference resource -> resources.add(resource.address());
        case Reference.VariableReference variable -> resources.addAll(findResources(variable.name(), visited));
        case Reference.TargetReference _,Reference.SelfReference _ -> {
        }
      }
    }
    return resources;
  }

  /**
   * Evaluates an expression. It reads variables and labels here, and attributes through a function.
   *
   * @param attributes the value of a reference to an attribute
   */
  Value evaluate(Expression expression, Function<Reference, Value> attributes) {
    return evaluate(expression, attributes, new HashSet<>());
  }

  private Value evaluate(Expression expression, Function<Reference, Value> attributes, Set<String> evaluating) {
    Map<Reference, Object> arguments = new HashMap<>();
    boolean isSensitive = false;
    for (Reference reference : expression.getReferences()) {
      Value value = switch (reference) {
        case Reference.VariableReference variable -> evaluateVariable(variable.name(), attributes, evaluating);
        case Reference.TargetReference label -> new Value.Known(target.getLabels().get(label.label()), null, false);
        case Reference.ResourceReference _,Reference.SelfReference _ -> attributes.apply(reference);
      };
      if (!(value instanceof Value.Known known)) {
        return new Value.Unknown();
      }
      arguments.put(reference, known.value());
      isSensitive = isSensitive || known.isSensitive();
    }
    Object result = expression.evaluate(arguments);
    return new Value.Known(result, isSensitive ? TypeSchema.SENSITIVE : result, isSensitive);
  }

  private Value evaluateVariable(String name, Function<Reference, Value> attributes, Set<String> evaluating) {
    Node value = (values.containsKey(name) ? values.get(name) : config.variables().get(name).defaultValue()).resolve(
        target, "var." + name);
    if (!evaluating.add(name)) {
      throw new ConfigException(value.location(), "var." + name + " refers to itself.");
    }
    Expression expression = compiler.compile(value.asText("var." + name), value.location(), null);
    Value result = evaluate(expression, attributes, evaluating);
    evaluating.remove(name);
    return result;
  }
}
