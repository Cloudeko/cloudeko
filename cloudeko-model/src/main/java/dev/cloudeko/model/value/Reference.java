package dev.cloudeko.model.value;

import dev.cloudeko.model.Location;

/**
 * A value that is known only at plan time: a variable, a target label, or a resource attribute, including an
 * attribute of the resource that has the key. Its {@code toString} returns the reference as {@code cloudeko.yaml}
 * writes it, such as {@code var.memory}.
 */
public sealed interface Reference<T> extends Value<T> permits VariableReference, TargetReference,
    AttributeReference, SelfReference {

  /**
   * @return the type of the value it reads
   */
  ValueType getType();

  /**
   * @return {@code null}, because a reference has the location of the value that contains it
   */
  @Override
  default Location getLocation() {
    return null;
  }
}
