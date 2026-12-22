package dev.cloudeko.cli.tests.output;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.output.Color;
import dev.cloudeko.cli.output.TextStyle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class TextStyleTest {

  @ParameterizedTest
  @CsvSource({ "RED, 31", "GREEN, 32", "YELLOW, 33", "BLUE, 34", "MAGENTA, 35", "CYAN, 36",
      "BRIGHT_MAGENTA, 95", "DIM, 2" })
  void paintsTextInTheCodeOfItsColor(Color color, int code) {
    assertThat(new TextStyle(true).paint(color, "text")).isEqualTo("\u001B[" + code + "mtext\u001B[0m");
  }

  @ParameterizedTest
  @EnumSource(Color.class)
  void leavesTextAsItIsWithoutColors(Color color) {
    assertThat(new TextStyle(false).paint(color, "text")).isEqualTo("text");
  }

  @ParameterizedTest
  @EnumSource(Color.class)
  void paintsEmptyTextOnlyInColors(Color color) {
    assertThat(new TextStyle(false).paint(color, "")).isEmpty();
    assertThat(new TextStyle(true).paint(color, "")).isEqualTo("\u001B[" + color.getCode() + "m\u001B[0m");
  }
}
