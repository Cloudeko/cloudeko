package dev.cloudeko.cli.output;

public final class TextStyle {

  private final boolean isColored;

  public TextStyle(boolean isColored) {
    this.isColored = isColored;
  }

  public String paint(Color color, String text) {
    return isColored ? "\u001B[" + color.getCode() + "m" + text + "\u001B[0m" : text;
  }
}
