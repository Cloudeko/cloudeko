package dev.cloudeko.orchestrator.tests;

import io.vertx.core.Vertx;
import io.vertx.junit5.ParameterClosingConsumer;
import io.vertx.junit5.VertxExtensionParameterProvider;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;

public final class ProjectFilesParameterProvider implements VertxExtensionParameterProvider<ProjectFiles> {

  @Override
  public Class<ProjectFiles> type() {
    return ProjectFiles.class;
  }

  @Override
  public String key() {
    return "cloudeko.orchestrator.project-files";
  }

  @Override
  public ProjectFiles newInstance(ExtensionContext extensionContext, ParameterContext parameterContext) {
    try {
      return new ProjectFiles(Vertx.vertx(), Files.createTempDirectory("cloudeko-orchestrator"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public ParameterClosingConsumer<ProjectFiles> parameterClosingConsumer() {
    return files -> {
      files.getVertx().close().await();
      try (Stream<Path> paths = Files.walk(files.getFolder())) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
          Files.delete(path);
        }
      }
    };
  }
}
