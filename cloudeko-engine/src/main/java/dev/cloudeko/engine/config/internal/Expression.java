package dev.cloudeko.engine.config.internal;

import java.util.Map;
import java.util.Set;

/**
 * A compiled value: text with any number of {@code ${…}} in it.
 */
public interface Expression {

  Set<Reference> getReferences();

  /**
   * Returns whether it always evaluates to a {@link String}: text with expressions put in, or one expression of type
   * string.
   */
  boolean isText();

  /**
   * Returns whether it holds no {@code ${…}}, and so evaluates to its text.
   */
  boolean isLiteral();

  /**
   * Returns a value of the type it evaluates to, such as {@code 0} for an int, to check against a schema before its
   * references have values.
   *
   * @throws ConfigException when its type has no value in JSON, such as dyn
   */
  Object getPlaceholder();

  /**
   * Evaluates it. A value that is only one expression keeps its type, and anything else is text with the value of each
   * expression put in.
   *
   * @param values the value of each of its references
   * @throws ConfigException when an expression fails, such as on a key that a map does not hold
   */
  Object evaluate(Map<Reference, Object> values);
}
