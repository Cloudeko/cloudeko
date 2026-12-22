package dev.cloudeko.orchestrator.tests;

import static org.assertj.core.api.Assertions.catchThrowableOfType;

import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Vertx;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

public final class ProjectFiles {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final Vertx vertx;
  private final Path folder;
  private final String header;

  public ProjectFiles(Vertx vertx, Path folder) {
    this.vertx = vertx;
    this.folder = folder;
    try (InputStream config = ProjectFiles.class.getResourceAsStream("/projects/two-targets/cloudeko.yaml")) {
      this.header = new String(config.readAllBytes(), StandardCharsets.UTF_8);
      Files.writeString(folder.resolve("dev.vars.yaml"), "{}\n");
      Files.writeString(folder.resolve("production.vars.yaml"), "{}\n");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  Vertx getVertx() {
    return vertx;
  }

  Path getFolder() {
    return folder;
  }

  public String getFile() {
    return folder.resolve("cloudeko.yaml").toString();
  }

  public String getHeader() {
    return header;
  }

  public Project read(String content) throws IOException, TimeoutException {
    Files.writeString(folder.resolve("cloudeko.yaml"), content);
    return ProjectReader.create(vertx).read(folder.toString()).await(TIMEOUT);
  }

  public Project readWithValues(String content, String values) throws IOException, TimeoutException {
    return values("production", values).read(content);
  }

  public ProjectFiles values(String environment, String values) throws IOException {
    Files.writeString(folder.resolve(environment + ".vars.yaml"), values);
    return this;
  }

  public String valuesAt(int line, int column) {
    return folder.resolve("production.vars.yaml") + ":" + line + ":" + column + ": ";
  }

  public ProjectException readFailure(String content) {
    return catchThrowableOfType(ProjectException.class, () -> read(content));
  }

  public String at(int line, int column) {
    return getFile() + ":" + line + ":" + column + ": ";
  }
}
