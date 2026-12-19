package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.shaded.cel.common.types.CelType;
import dev.cloudeko.engine.shaded.cel.runtime.CelEvaluationException;
import dev.cloudeko.engine.shaded.cel.runtime.CelRuntime;
import java.util.HashMap;
import java.util.Map;

/**
 * One compiled {@code ${…}}.
 *
 * @param source the expression as it was written
 * @param variablesByReference the CEL variable that stands for each reference in the program
 */
record Interpolation(String source, CelRuntime.Program program, Map<Reference, String> variablesByReference,
    CelType type) {

  Object evaluate(Map<Reference, Object> values, Location location) {
    Map<String, Object> variables = new HashMap<>();
    variablesByReference.forEach((reference, variable) -> {
      if (!values.containsKey(reference)) {
        throw new IllegalArgumentException("No value is given for " + reference + ".");
      }
      variables.put(variable, values.get(reference));
    });
    try {
      return program.eval(variables);
    } catch (CelEvaluationException e) {
      throw new ConfigException(location, "${" + source + "}: " + e.getMessage() + ".");
    }
  }
}
