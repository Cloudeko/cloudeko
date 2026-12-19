package dev.cloudeko.engine.plan.impl;

/**
 * A value of a key while it is evaluated.
 */
sealed interface Value {

  /**
   * @param shown the value as a plan shows it, with each sensitive part masked
   * @param isSensitive whether any part of it comes from a sensitive attribute
   */
  record Known(Object value, Object shown, boolean isSensitive) implements Value {
  }

  /**
   * A value that refers to an attribute known only after an apply.
   */
  record Unknown() implements Value {
  }
}
