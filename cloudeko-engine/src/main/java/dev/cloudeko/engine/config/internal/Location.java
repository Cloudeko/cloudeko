package dev.cloudeko.engine.config.internal;

/**
 * Where a value was written: its file, and its line and column, both counted from 1.
 */
public record Location(String file, int line, int column) {

  /**
   * Returns {@code file:line:column}, as compilers write it.
   */
  @Override
  public String toString() {
    return file + ":" + line + ":" + column;
  }
}
