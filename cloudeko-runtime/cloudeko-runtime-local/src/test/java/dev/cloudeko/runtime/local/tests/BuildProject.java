package dev.cloudeko.runtime.local.tests;

import dev.cloudeko.common.ContentDigest;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.local.impl.BuildsProvider;
import dev.cloudeko.runtime.local.impl.BuildsProviderFactory;
import io.vertx.core.Vertx;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

final class BuildProject {

  static final ResourceAddress APP = new ResourceAddress("builds", "app");

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final Vertx vertx;
  private final Path folder;
  private final Path dataFolder;
  private final BuildsProvider provider;

  BuildProject(Vertx vertx, Path folder, boolean isBundle) throws IOException {
    this.vertx = vertx;
    this.folder = Files.createDirectories(folder.resolve("project"));
    this.dataFolder = folder.resolve("data");
    this.provider = new BuildsProviderFactory().create(vertx, new ProviderOptions().setProjectFolder(this.folder
        .toString()).setDataFolder(dataFolder.toString())
        .setEnvironmentFolder(dataFolder.resolve("environments/dev").toString())
        .setBundle(isBundle));
  }

  Path getFolder() {
    return folder;
  }

  Path getDataFolder() {
    return dataFolder;
  }

  BuildsProvider getProvider() {
    return provider;
  }

  BuildProject file(String path, String content) throws IOException {
    Files.createDirectories(folder.resolve(path).getParent());
    Files.writeString(folder.resolve(path), content);
    return this;
  }

  String read(String path) throws IOException {
    return Files.readString(folder.resolve(path));
  }

  void deleteFolder(String path) throws IOException {
    try (Stream<Path> paths = Files.walk(folder.resolve(path))) {
      for (Path file : paths.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }

  Path getEnvironmentFolder() {
    return dataFolder.resolve("environments/dev");
  }

  Path getCacheFolder() {
    return dataFolder.resolve("cache/builds");
  }

  Path getRunFolder(String key) {
    return getCacheFolder().resolve(key.substring(key.indexOf(':') + 1));
  }

  BuildProject git(String... arguments) throws IOException, InterruptedException {
    List<String> command = new ArrayList<>(List.of("git"));
    command.addAll(List.of(arguments));
    Process process = new ProcessBuilder(command).directory(folder.toFile())
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .start();
    int exitCode = process.waitFor();
    if (exitCode != 0) {
      throw new IllegalStateException(String.join(" ", command) + " exited with code " + exitCode + ".");
    }
    return this;
  }

  long countRuns() throws IOException {
    Path runs = folder.resolve("runs.txt");
    return Files.exists(runs) ? Files.readAllLines(runs).size() : 0;
  }

  BuildSpecification specification(String script) {
    return new BuildSpecification().setDir("app")
        .setCommand(List.of("sh", "-c", "echo run >> '" + folder.resolve("runs.txt") + "'; " + script))
        .setPath(List.of())
        .setEnv(Map.of())
        .setInputs(List.of(BuildType.DEFAULT_INPUTS))
        .setOutputs(List.of("out/**"));
  }

  String digest(String directory, List<String> paths) throws TimeoutException {
    return ContentDigest.create(vertx).digest(folder.resolve(directory).toString(), paths).await(TIMEOUT);
  }

  BuildStatus apply(BuildSpecification specification) throws TimeoutException {
    return apply(specification, Map.of());
  }

  BuildStatus apply(BuildSpecification specification, Map<String, String> keyDigests) throws TimeoutException {
    return provider.apply(new ApplyRequest<BuildSpecification, BuildStatus>().setAddress(APP)
        .setSpecification(specification)
        .setKeyDigests(keyDigests)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  PlanResponse<BuildStatus> plan(BuildSpecification specification, BuildStatus prior) throws TimeoutException {
    return plan(specification, prior, Map.of());
  }

  PlanResponse<BuildStatus> plan(BuildSpecification specification, BuildStatus prior, Map<String, String> keyDigests)
      throws TimeoutException {
    return provider.plan(new PlanRequest<BuildSpecification, BuildStatus>().setAddress(APP)
        .setPrior(prior)
        .setSpecification(specification)
        .setKeyDigests(keyDigests)).await(TIMEOUT);
  }
}
