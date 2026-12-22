package dev.cloudeko.common.testing;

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

public final class ProjectFolderParameterProvider implements VertxExtensionParameterProvider<ProjectFolder> {

  @Override
  public Class<ProjectFolder> type() {
    return ProjectFolder.class;
  }

  @Override
  public String key() {
    return "cloudeko.project-folder";
  }

  @Override
  public ProjectFolder newInstance(ExtensionContext extensionContext, ParameterContext parameterContext) {
    try {
      return new ProjectFolder(Files.createTempDirectory("cloudeko-project").toRealPath());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public ParameterClosingConsumer<ProjectFolder> parameterClosingConsumer() {
    return project -> {
      try (Stream<Path> paths = Files.walk(project.getFolder())) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
          Files.delete(path);
        }
      }
    };
  }
}
