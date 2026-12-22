package dev.cloudeko.cli.output;

public enum Color {
  RED(31),
  GREEN(32),
  YELLOW(33),
  BLUE(34),
  MAGENTA(35),
  CYAN(36),
  BRIGHT_MAGENTA(95),
  DIM(2);

  private final int code;

  Color(int code) {
    this.code = code;
  }

  public int getCode() {
    return code;
  }
}
