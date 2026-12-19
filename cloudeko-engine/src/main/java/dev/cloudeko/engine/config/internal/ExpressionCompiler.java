package dev.cloudeko.engine.config.internal;

/**
 * Compiles text with {@code ${…}} in it against the variables, the labels, the resources and the schemas of their
 * attributes.
 */
public interface ExpressionCompiler {

  /**
   * Compiles text.
   *
   * @param section the section of the resource that the text is a key of, which {@code self} reads, or {@code null}
   * outside a resource
   * @throws ConfigException on a reference to a variable, a label, a resource or an attribute that does not exist, on
   * an expression that CEL refuses, and on a list or a map put into text
   */
  Expression compile(String text, Location location, String section);
}
