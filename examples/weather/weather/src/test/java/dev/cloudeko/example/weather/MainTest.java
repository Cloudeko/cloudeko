package dev.cloudeko.example.weather;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

  private record Run(int exitCode, String output) {
  }

  private Run run(Map<String, String> environment, String... arguments) throws IOException, InterruptedException {
    ProcessBuilder builder = new ProcessBuilder(Stream.concat(Stream.of(Path.of(System.getProperty("java.home"), "bin",
        "java").toString(), "-cp", System.getProperty("java.class.path"), Main.class.getName()), Stream.of(arguments))
        .toList()).redirectErrorStream(true);
    builder.environment().keySet().removeIf(name -> name.equals("PORT") || name.startsWith("WEATHER_") || name
        .endsWith("_SOCKET"));
    builder.environment().putAll(environment);
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    return new Run(process.waitFor(), output);
  }

  @Test
  void migratesAndExitsWithMigrate() throws IOException, InterruptedException {
    Run run = run(Map.of(), "migrate");

    assertThat(run.exitCode()).isZero();
    assertThat(run.output()).isEqualTo("Migrated the weather database: the example has no tables to change.\n");
  }

  @Test
  void neverMigratesWhenItStarts() throws IOException, InterruptedException {
    Run run = run(Map.of("WEATHER_UNITS", "metric", "WEATHER_UPSTREAM", "http://127.0.0.1:1"));

    assertThat(run.exitCode()).isEqualTo(1);
    assertThat(run.output()).isEqualTo("Variable 'PORT' is not set.\n");
  }

  @Test
  void failsOnUnitsItDoesNotKnow() throws IOException, InterruptedException {
    Run run = run(Map.of("PORT", "0", "WEATHER_UNITS", "kelvin", "WEATHER_UPSTREAM", "http://127.0.0.1:1"));

    assertThat(run.exitCode()).isEqualTo(1);
    assertThat(run.output()).isEqualTo("Variable 'WEATHER_UNITS' is 'kelvin', and must be 'metric' or 'imperial'.\n");
  }

  @Test
  void failsWithoutTheUpstream() throws IOException, InterruptedException {
    Run run = run(Map.of("PORT", "0", "WEATHER_UNITS", "metric"));

    assertThat(run.exitCode()).isEqualTo(1);
    assertThat(run.output()).isEqualTo("Variable 'WEATHER_UPSTREAM' is not set.\n");
  }

  @Test
  void failsWithoutTheStateSocket() throws IOException, InterruptedException {
    Run run = run(Map.of("PORT", "0", "WEATHER_UNITS", "metric", "WEATHER_UPSTREAM", "http://127.0.0.1:1"));

    assertThat(run).isEqualTo(new Run(1, "Variable 'STATE_SOCKET' is not set.\n"));
  }

  @Test
  void failsWithoutThePubSubSocket(@TempDir Path folder) throws IOException, InterruptedException {
    Run run = run(Map.of("PORT", "0", "WEATHER_UNITS", "metric", "WEATHER_UPSTREAM", "http://127.0.0.1:1",
        "STATE_SOCKET", folder.resolve("state.sock").toString()));

    assertThat(run).isEqualTo(new Run(1, "Variable 'PUBSUB_SOCKET' is not set.\n"));
  }

  @Test
  void failsWhenTheServicesDoNotRun(@TempDir Path folder) throws IOException, InterruptedException {
    Run run = run(Map.of("PORT", "0", "WEATHER_UNITS", "metric", "WEATHER_UPSTREAM", "http://127.0.0.1:1",
        "STATE_SOCKET", folder.resolve("state.sock").toString(), "PUBSUB_SOCKET", folder.resolve("pubsub.sock")
            .toString()));

    assertThat(run.exitCode()).isEqualTo(1);
    assertThat(run.output()).startsWith("Weather cannot start: ").containsAnyOf(folder.resolve("state.sock")
        .toString(), folder.resolve("pubsub.sock").toString());
  }

  @Test
  void refusesOtherArguments() throws IOException, InterruptedException {
    assertThat(run(Map.of(), "migrate", "now")).isEqualTo(new Run(1, "Usage: weather [migrate]\n"));
    assertThat(run(Map.of(), "serve").exitCode()).isEqualTo(1);
  }
}
