package dev.cloudeko.yaml;

import dev.cloudeko.model.Project;
import dev.cloudeko.yaml.impl.ProjectReaderImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;

/**
 * A reader of project folders. It reads {@code cloudeko.yaml} and the values file for each environment into a
 * {@link Project}, and reads {@code cloudeko.lock}, when the folder has one, into its
 * {@link dev.cloudeko.model.ArtifactLock}. Each resource key maps to a setter of the typed resource, so an unknown key,
 * a value with the wrong type, and a reference to nothing each fail with their file, line, and column.
 *
 * <pre>{@code
 * Project project = ProjectReader.create(vertx).read("weather").await();
 * }</pre>
 */
public interface ProjectReader {

  static ProjectReader create(Vertx vertx) {
    return new ProjectReaderImpl(vertx.fileSystem());
  }

  /**
   * Reads a project folder.
   *
   * @param folder the project folder, which contains {@code cloudeko.yaml}
   * @return the project, or a {@link dev.cloudeko.model.ProjectException} for the first error
   */
  Future<Project> read(String folder);
}
