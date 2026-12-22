package dev.cloudeko.common.testing;

import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

public final class ProjectFolder {

  private final Path folder;

  public ProjectFolder(Path folder) {
    this.folder = folder;
  }

  public Path getFolder() {
    return folder;
  }

  public Path getDataFolder() {
    return folder.resolve(".cloudeko");
  }

  public Path getRuntimeFolder() {
    return folder.resolve(".run");
  }

  public ProjectFolder config(String content) {
    return file("cloudeko.yaml", content);
  }

  public ProjectFolder file(String path, String content) {
    try {
      Files.createDirectories(folder.resolve(path).getParent());
      Files.writeString(folder.resolve(path), content);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return this;
  }

  public ProjectFolder copy(String name) {
    URL config = ProjectFolder.class.getResource("/projects/" + name + "/cloudeko.yaml");
    if (config == null) {
      throw new IllegalArgumentException("The test-jar has no project " + name + ".");
    }
    try {
      URI uri = config.toURI();
      if (!uri.getScheme().equals("jar")) {
        copyFiles(Path.of(uri).getParent());
        return this;
      }
      try (FileSystem jar = FileSystems.newFileSystem(uri, Map.of())) {
        copyFiles(jar.getPath("/projects/" + name));
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
    return this;
  }

  private void copyFiles(Path source) throws IOException {
    try (Stream<Path> files = Files.walk(source)) {
      for (Path file : files.filter(Files::isRegularFile).toList()) {
        Path target = folder.resolve(source.relativize(file).toString());
        Files.createDirectories(target.getParent());
        Files.copy(file, target);
      }
    }
  }

  public ProjectFolder example(String name) {
    try (Stream<Path> files = Files.list(Path.of("..", "examples", name).toAbsolutePath().normalize())) {
      for (Path file : files.filter(file -> file.getFileName().toString().equals("cloudeko.yaml") || file
          .getFileName().toString().endsWith(".vars.yaml")).toList()) {
        Files.copy(file, folder.resolve(file.getFileName()));
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return this;
  }

  public String read(String path) {
    try {
      return Files.readString(folder.resolve(path));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public ProjectFolder edit(String path, String text, String replacement) {
    String content = read(path);
    if (!content.contains(text)) {
      throw new IllegalArgumentException(path + " has no " + text);
    }
    return file(path, content.replace(text, replacement));
  }

  public int append(String path, String text) {
    String content = read(path);
    file(path, content + text);
    return (int) content.lines().count() + 1;
  }

  public JsonObject state(String environment) {
    return new JsonObject(read(".cloudeko/environments/" + environment + "/state.json"));
  }

}
