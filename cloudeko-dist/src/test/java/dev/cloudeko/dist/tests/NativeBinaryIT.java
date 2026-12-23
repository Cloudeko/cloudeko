package dev.cloudeko.dist.tests;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NativeBinaryIT {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final Path binary = Path.of(System.getProperty("cloudeko.binary"));
  private final Path example = Path.of(System.getProperty("cloudeko.example")).toAbsolutePath().normalize();

  @TempDir
  private Path folder;

  private Process start(List<String> arguments) throws IOException {
    List<String> command = new ArrayList<>(List.of(binary.toString()));
    command.addAll(arguments);
    return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(folder.resolve("output.txt")
        .toFile()).start();
  }

  private int exitCode(Process process) throws InterruptedException, ExecutionException, TimeoutException {
    return process.onExit().get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).exitValue();
  }

  private String output() throws IOException {
    return Files.readString(folder.resolve("output.txt"), StandardCharsets.UTF_8);
  }

  private List<String> options(Path project) {
    return List.of("--project", project.toString(), "--data", folder.resolve("data").toString(), "--runtime",
        folder.resolve("run").toString(), "--supervisor-socket", folder.resolve("supervisor.sock").toString(),
        "--artifacts-socket", folder.resolve(
            "artifacts.sock").toString(),
        "--kms-socket", folder.resolve("kms.sock").toString());
  }

  @Test
  void printsItsUsageAndExitsWithTwoWithoutArguments() throws Exception {
    int exitCode = exitCode(start(List.of()));

    assertThat(exitCode).isEqualTo(2);
    assertThat(output()).contains("Usage: cloudeko", "validate", "lock", "build", "plan", "apply", "dev", "destroy",
        "secret", "serve", "update", "logs", "status");
  }

  @Test
  void validatesTheWeatherExample() throws Exception {
    List<String> arguments = new ArrayList<>(List.of("validate"));
    arguments.addAll(options(example));

    int exitCode = exitCode(start(arguments));

    assertThat(exitCode).isZero();
    assertThat(output()).isEqualTo("cloudeko.yaml is valid for every target and environment." + System.lineSeparator());
  }

  @Test
  void failsOnABrokenCopyOfTheExampleWithItsLineAndColumn() throws Exception {
    Path project = Files.createDirectories(folder.resolve("project"));
    for (String file : List.of("dev.vars.yaml", "staging.vars.yaml", "production.vars.yaml")) {
      Files.copy(example.resolve(file), project.resolve(file));
    }
    String original = Files.readString(example.resolve("cloudeko.yaml"));
    String broken = original.replaceFirst("    strip: 1\n", "    strip: one\n");
    assertThat(broken).isNotEqualTo(original);
    Files.writeString(project.resolve("cloudeko.yaml"), broken);
    List<String> arguments = new ArrayList<>(List.of("validate"));
    arguments.addAll(options(project));

    int exitCode = exitCode(start(arguments));

    assertThat(exitCode).isEqualTo(1);
    assertThat(output()).isEqualTo(project.resolve("cloudeko.yaml")
        + ":31:12: artifacts.java.strip must be an integer." + System.lineSeparator());
  }

  @Test
  void failsOnAnOperatorInsideAReferenceWithItsLineAndColumn() throws Exception {
    Path project = Files.createDirectories(folder.resolve("project"));
    for (String file : List.of("dev.vars.yaml", "staging.vars.yaml", "production.vars.yaml")) {
      Files.copy(example.resolve(file), project.resolve(file));
    }
    String original = Files.readString(example.resolve("cloudeko.yaml"));
    String broken = original.replace("    dir: ${builds.frontend.dir}/frontend/dist\n",
        "    dir: ${builds.frontend.dir + 1}/frontend/dist\n");
    assertThat(broken).isNotEqualTo(original);
    Files.writeString(project.resolve("cloudeko.yaml"), broken);
    List<String> arguments = new ArrayList<>(List.of("validate"));
    arguments.addAll(options(project));

    int exitCode = exitCode(start(arguments));

    assertThat(exitCode).isEqualTo(1);
    assertThat(output()).startsWith(project.resolve("cloudeko.yaml") + ":165:").contains("builds.frontend.dir + 1");
  }

  @Test
  void listsThePackagesOfAFeedWhoseEd25519SignatureMatches() throws Exception {
    UpdateFeedServer feed = new UpdateFeedServer();
    try {
      Path project = feed.writeProject(Files.createDirectories(folder.resolve("project")));
      List<String> arguments = new ArrayList<>(List.of("update", "list", "--env", "dev"));
      arguments.addAll(options(project));

      int exitCode = exitCode(start(arguments));

      assertThat(output()).contains("app", "2", "The second version");
      assertThat(exitCode).isZero();
    } finally {
      feed.stop();
    }
  }

  @Test
  void refusesAFeedWhoseSignatureDoesNotMatch() throws Exception {
    UpdateFeedServer feed = new UpdateFeedServer();
    try {
      Path project = feed.writeProject(Files.createDirectories(folder.resolve("project")));
      feed.tamper();
      List<String> arguments = new ArrayList<>(List.of("update", "list", "--env", "dev"));
      arguments.addAll(options(project));

      int exitCode = exitCode(start(arguments));

      assertThat(exitCode).isEqualTo(1);
      assertThat(output()).contains("feed.json");
    } finally {
      feed.stop();
    }
  }
}
