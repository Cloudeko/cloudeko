package dev.cloudeko.cli.tests.output;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.output.LogFormat;
import dev.cloudeko.cli.output.TextStyle;
import dev.cloudeko.runtime.workload.LogLine;
import dev.cloudeko.runtime.workload.LogStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LogFormatTest {

  private LogLine line(String workload, LogStream stream, String text) {
    return new LogLine().setWorkload(workload).setStream(stream).setText(text);
  }

  @Test
  void padsEachNameToTheWidestNameItKnows() {
    LogFormat format = new LogFormat(new TextStyle(false));
    format.add(List.of("weather", "frontend", "migrate-weather"));

    assertThat(format.format(line("weather", LogStream.STDOUT, "Weather 1.0.0 listens on port 8081")))
        .isEqualTo("weather         | Weather 1.0.0 listens on port 8081");
    assertThat(format.format(line("migrate-weather", LogStream.STDOUT, "Migrated")))
        .isEqualTo("migrate-weather | Migrated");
  }

  @Test
  void widensForAWorkloadItLearnsFromALine() {
    LogFormat format = new LogFormat(new TextStyle(false));
    format.add(List.of("web"));

    assertThat(format.format(line("frontend", LogStream.STDOUT, "<-- GET /"))).isEqualTo("frontend | <-- GET /");
    assertThat(format.format(line("web", LogStream.STDOUT, "ready"))).isEqualTo("web      | ready");
  }

  @Test
  void neverNarrowsForANarrowerWorkload() {
    LogFormat format = new LogFormat(new TextStyle(false));
    format.add(List.of("frontend"));

    format.add(List.of("a"));

    assertThat(format.format(line("a", LogStream.STDOUT, "x"))).isEqualTo("a        | x");
  }

  @Test
  void keepsAnEmptyLine() {
    LogFormat format = new LogFormat(new TextStyle(false));

    assertThat(format.format(line("web", LogStream.STDOUT, ""))).isEqualTo("web | ");
  }

  @Test
  void usesThePlainSeparatorForTheStandardErrorWithoutColors() {
    LogFormat format = new LogFormat(new TextStyle(false));

    assertThat(format.format(line("web", LogStream.STDERR, "failed"))).isEqualTo("web | failed");
  }

  @ParameterizedTest
  @CsvSource({ "0, 36", "1, 35", "2, 33", "3, 32", "4, 34", "5, 95", "6, 36", "7, 35" })
  void colorsEachWorkloadInTheOrderItLearnsThem(int index, int code) {
    LogFormat format = new LogFormat(new TextStyle(true));
    format.add(List.of("w0", "w1", "w2", "w3", "w4", "w5", "w6", "w7"));

    assertThat(format.format(line("w" + index, LogStream.STDOUT, "text"))).isEqualTo("\u001B[" + code + "mw"
        + index + "\u001B[0m | text");
  }

  @Test
  void keepsTheColorOfAWorkloadItKnows() {
    LogFormat format = new LogFormat(new TextStyle(true));
    format.add(List.of("weather", "frontend"));

    format.add(List.of("frontend", "weather", "state"));

    assertThat(format.format(line("weather", LogStream.STDOUT, "a"))).startsWith("\u001B[36mweather ");
    assertThat(format.format(line("frontend", LogStream.STDOUT, "b"))).startsWith("\u001B[35mfrontend");
    assertThat(format.format(line("state", LogStream.STDOUT, "c"))).startsWith("\u001B[33mstate ");
  }

  @Test
  void paintsTheSeparatorOfTheStandardErrorRed() {
    LogFormat format = new LogFormat(new TextStyle(true));

    assertThat(format.format(line("web", LogStream.STDERR, "failed"))).isEqualTo(
        "\u001B[36mweb\u001B[0m \u001B[31m|\u001B[0m failed");
  }

  @Test
  void leavesTheSeparatorOfTheStandardOutputPlain() {
    LogFormat format = new LogFormat(new TextStyle(true));

    assertThat(format.format(line("web", LogStream.STDOUT, "ready"))).isEqualTo("\u001B[36mweb\u001B[0m | ready");
  }
}
