package dev.cloudeko.engine.config.impl;

import dev.cloudeko.engine.config.internal.ConfigException;
import dev.cloudeko.engine.config.internal.Expression;
import dev.cloudeko.engine.config.internal.Location;
import dev.cloudeko.engine.config.internal.Reference;
import dev.cloudeko.engine.shaded.cel.common.types.CelKind;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ExpressionImpl implements Expression {

  private final List<String> literals;
  private final List<Interpolation> interpolations;
  private final Location location;

  ExpressionImpl(List<String> literals, List<Interpolation> interpolations, Location location) {
    this.literals = literals;
    this.interpolations = interpolations;
    this.location = location;
  }

  @Override
  public Set<Reference> getReferences() {
    Set<Reference> references = new LinkedHashSet<>();
    interpolations.forEach(interpolation -> references.addAll(interpolation.variablesByReference().keySet()));
    return references;
  }

  @Override
  public boolean isText() {
    return !isSingle() || interpolations.getFirst().type().kind() == CelKind.STRING;
  }

  @Override
  public boolean isLiteral() {
    return interpolations.isEmpty();
  }

  @Override
  public Object getPlaceholder() {
    if (!isSingle()) {
      return "";
    }
    Interpolation interpolation = interpolations.getFirst();
    return switch (interpolation.type().kind()) {
      case STRING -> "";
      case INT, UINT -> 0;
      case DOUBLE -> 0.5;
      case BOOL -> false;
      case MAP -> new JsonObject();
      case LIST -> new JsonArray();
      default -> throw new ConfigException(location, "${" + interpolation.source() + "}: a value of type "
          + interpolation.type().name() + " cannot be checked against the schema of its key.");
    };
  }

  @Override
  public Object evaluate(Map<Reference, Object> values) {
    if (isSingle()) {
      return interpolations.getFirst().evaluate(values, location);
    }
    StringBuilder text = new StringBuilder(literals.getFirst());
    for (int index = 0; index < interpolations.size(); index++) {
      text.append(interpolations.get(index).evaluate(values, location)).append(literals.get(index + 1));
    }
    return text.toString();
  }

  /**
   * Returns whether the text is only one expression, which keeps its type.
   */
  boolean isSingle() {
    return interpolations.size() == 1 && literals.getFirst().isEmpty() && literals.getLast().isEmpty();
  }
}
