package dev.cloudeko.yaml.impl;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.DecodeException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ProjectReaderImpl implements ProjectReader {

  private static final String LOCK = "cloudeko.lock";

  private final FileSystem fileSystem;

  public ProjectReaderImpl(FileSystem fileSystem) {
    this.fileSystem = fileSystem;
  }

  @Override
  public Future<Project> read(String folder) {
    String file = Path.of(folder, "cloudeko.yaml").toString();
    Future<ProjectParser> parser = fileSystem.readFile(file).compose(content -> parse(file, content)).compose(
        this::newParser);
    Future<Map<String, String>> files = parser.compose(this::parseEnvironments);
    Future<Map<String, Node>> values = files.compose(read -> readValues(folder, read));
    Future<Project> project = values.compose(read -> parseProject(parser.result(), files.result(), read));
    Future<Boolean> hasLock = project.compose(_ -> fileSystem.exists(Path.of(folder, LOCK).toString()));
    Future<Void> lock = hasLock.compose(exists -> exists ? readLock(folder, project.result())
        : Future
            .succeededFuture());
    return lock.map(_ -> project.result());
  }

  private Future<Void> readLock(String folder, Project project) {
    String file = Path.of(folder, LOCK).toString();
    return fileSystem.readFile(file).compose(content -> putDigests(project, file, content));
  }

  private Future<Void> putDigests(Project project, String file, Buffer content) {
    try {
      new ArtifactLock(content.toJsonObject()).getDigests().forEach(project.getArtifactLock()::put);
      project.addFile(LOCK);
      return Future.succeededFuture();
    } catch (DecodeException | IllegalArgumentException | ClassCastException e) {
      return Future.failedFuture(new ProjectException(new Location(file, 1, 1), "cloudeko.lock is not a JSON object "
          + "of each URL and its sha256: " + e.getMessage()));
    }
  }

  private Future<Node> parse(String file, Buffer content) {
    try {
      return Future.succeededFuture(new YamlFile(file).parse(content.toString()));
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
  }

  private Future<ProjectParser> newParser(Node document) {
    try {
      return Future.succeededFuture(new ProjectParser(document));
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
  }

  private Future<Map<String, String>> parseEnvironments(ProjectParser parser) {
    try {
      return Future.succeededFuture(parser.parseEnvironments());
    } catch (ProjectException e) {
      return Future.failedFuture(e);
    }
  }

  private Future<Map<String, Node>> readValues(String folder, Map<String, String> files) {
    List<String> environments = List.copyOf(files.keySet());
    List<Future<Node>> reads = environments.stream().map(environment -> {
      String file = Path.of(folder, files.get(environment)).toString();
      return fileSystem.readFile(file).compose(content -> parse(file, content));
    }).toList();
    return Future.all(reads).map(_ -> {
      Map<String, Node> values = new LinkedHashMap<>();
      environments.forEach(environment -> values.put(environment, reads.get(environments.indexOf(environment))
          .result()));
      return values;
    });
  }

  private Future<Project> parseProject(ProjectParser parser, Map<String, String> files, Map<String, Node> values) {
    try {
      return Future.succeededFuture(parser.parse(files, values));
    } catch (ProjectException | IllegalArgumentException e) {
      return Future.failedFuture(e);
    }
  }
}
