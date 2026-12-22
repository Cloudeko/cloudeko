package dev.cloudeko.model;

import java.io.Serializable;

/**
 * Where a value was written: its file, line, and column, with line and column counted from 1. A project built in code
 * has no locations.
 */
public record Location(String file, int line, int column) implements Serializable {

  /**
   * Returns {@code file:line:column}.
   */
  @Override
  public String toString() {
    return file + ":" + line + ":" + column;
  }
}
