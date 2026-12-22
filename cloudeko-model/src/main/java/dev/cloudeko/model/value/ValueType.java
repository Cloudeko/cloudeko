package dev.cloudeko.model.value;

/**
 * The type of a value that a reference reads or a key accepts. A value that is one reference has the type of that
 * reference, and text with references in it is text.
 */
public enum ValueType {

  TEXT("text"),
  INTEGER("an integer"),
  TEXT_LIST("a list of text"),
  TEXT_MAP("a map of text");

  private final String description;

  ValueType(String description) {
    this.description = description;
  }

  /**
   * @return the description that error messages use, such as {@code a list of text}
   */
  public String getDescription() {
    return description;
  }
}
