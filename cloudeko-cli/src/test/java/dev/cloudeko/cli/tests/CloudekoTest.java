package dev.cloudeko.cli.tests;

import static org.assertj.core.api.Assertions.assertThat;

import io.vertx.junit5.VertxExtension;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class CloudekoTest {

  @Test
  void printsItsUsageAndFailsWithoutACommand(Console console) {
    int exitCode = console.run();

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.output()).contains("Usage: cloudeko", "--project", "--data", "--runtime",
        "--supervisor-socket", "--artifacts-socket", "--kms-socket", "--distribution");
  }

  @Test
  void listsEveryCommand(Console console) {
    int exitCode = console.run("--help");

    assertThat(exitCode).isZero();
    assertThat(console.output()).contains("validate", "environments", "lock", "build", "plan", "apply", "dev",
        "destroy", "secret", "serve", "update", "start", "stop", "restart", "logs", "status");
  }

  @Test
  void printsNoColorsWhenTheOutputIsNotATerminal(Console console) {
    console.run("--help");

    assertThat(console.output()).doesNotContain("\u001B[");
  }

  @Test
  void printsTheUsageOfSecretAndFailsWithoutItsSubcommand(Console console) {
    int exitCode = console.run("secret");

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.output()).contains("Usage: cloudeko secret", "set");
  }

  @Test
  void printsTheUsageOfUpdateAndFailsWithoutItsSubcommand(Console console) {
    int exitCode = console.run("update");

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.output()).contains("Usage: cloudeko update", "list", "plan", "install", "rollback");
  }

  @ParameterizedTest
  @ValueSource(strings = { "bundle", "nothing" })
  void failsWithTwoOnACommandItDoesNotHave(String command, Console console) {
    int exitCode = console.run(command);

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).contains("'cloudeko " + command + "' is not a subcommand of 'cloudeko'");
  }

  @Test
  void failsWithTwoOnAnOptionItDoesNotHave(Console console) {
    int exitCode = console.run("validate", "--target", "linux");

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).contains("The option --target is unknown.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "plan", "apply", "destroy", "status", "logs web", "start", "start web", "stop",
      "stop web", "restart web", "secret set token",
      "update list", "update plan app 2", "update install app 2", "update rollback app" })
  void failsWithTwoWithoutTheEnvironment(String commandLine, Console console) {
    List<String> line = new ArrayList<>(List.of(commandLine.split(" ")));
    line.addAll(List.of("--project", "p", "--data", "d", "--runtime", "r", "--supervisor-socket", "s",
        "--artifacts-socket", "a", "--kms-socket", "k"));

    int exitCode = console.run(line.toArray(String[]::new));

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).contains("--env");
  }

  @ParameterizedTest
  @ValueSource(strings = { "plan", "apply", "destroy", "secret list", "update list" })
  void reportsAMissingValueOfTheEnvironmentAfterTheOptionsOfTheLauncher(String commandLine, Console console) {
    List<String> line = new ArrayList<>(List.of("--project", "p", "--data", "d", "--runtime", "r",
        "--supervisor-socket", "s", "--artifacts-socket", "a", "--kms-socket", "k", "--distribution", "x"));
    line.addAll(List.of(commandLine.split(" ")));
    line.add("--env");

    int exitCode = console.run(line.toArray(String[]::new));

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).contains("Option --env was specified, but no value was given.").doesNotContain(
        "Unknown argument");
  }

  @ParameterizedTest
  @ValueSource(strings = { "build --output o", "build --target linux-x64" })
  void failsWithTwoWithoutTheTargetOrTheOutputOfABuild(String commandLine, Console console) {
    int exitCode = console.run(commandLine.split(" "));

    assertThat(exitCode).isEqualTo(2);
    assertThat(console.error()).contains(commandLine.contains("--target") ? "--output" : "--target");
  }

  @ParameterizedTest
  @ValueSource(strings = { "logs --env dev", "restart --env dev", "secret set --env dev" })
  void failsWithTwoWithoutTheName(String commandLine, Console console) {
    int exitCode = console.run(commandLine.split(" "));

    assertThat(exitCode).isEqualTo(2);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      validate                                                                                   | The command line has no --project, the folder of cloudeko.yaml.
      validate --project p                                                                       | The command line has no --data, the folder of the state.
      validate --project p --data d                                                              | The command line has no --runtime, the folder of the sockets.
      validate --project p --data d --runtime r                                                  | The command line has no --supervisor-socket.
      validate --project p --data d --runtime r --supervisor-socket s                            | The command line has no --artifacts-socket.
      validate --project p --data d --runtime r --supervisor-socket s --artifacts-socket a       | The command line has no --kms-socket.
      --project p --data d --runtime r --supervisor-socket s --artifacts-socket a validate       | The command line has no --kms-socket.
      """)
  void failsWithOneNamingTheFirstOptionItDoesNotHave(String commandLine, String message, Console console) {
    int exitCode = console.run(commandLine.split(" "));

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo(message + System.lineSeparator());
  }
}
