package dev.cloudeko.common.impl;

import dev.cloudeko.common.FileSet;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.stream.Stream;

public final class FileSetImpl implements FileSet {

  private final Vertx vertx;

  public FileSetImpl(Vertx vertx) {
    this.vertx = vertx;
  }

  @Override
  public Future<List<String>> list(String folder, List<String> globs) {
    return vertx.executeBlocking(() -> select(walk(Path.of(folder)), globs), false);
  }

  @Override
  public List<String> select(List<String> paths, List<String> globs) {
    List<PathMatcher> included = matchers(globs.stream().filter(glob -> !glob.startsWith("!")));
    List<PathMatcher> excluded = matchers(globs.stream().filter(glob -> glob.startsWith("!")).map(glob -> glob
        .substring(1)));
    return paths.stream().filter(path -> matches(included, path) && !matches(excluded, path)).toList();
  }

  @Override
  public Future<String> fingerprint(String folder, List<String> paths) {
    return vertx.executeBlocking(() -> {
      Buffer lines = Buffer.buffer();
      for (String path : paths) {
        BasicFileAttributes attributes = Files.readAttributes(Path.of(folder, path), BasicFileAttributes.class,
            LinkOption.NOFOLLOW_LINKS);
        lines.appendString(path + "\0" + attributes.size() + "\0" + attributes.lastModifiedTime().toInstant() + "\n");
      }
      return lines;
    }, false).map(new ContentDigestImpl(vertx)::digest);
  }

  @Override
  public Future<Void> copy(String from, String to) {
    return vertx.executeBlocking(() -> {
      Path source = Path.of(from);
      for (String path : Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS) ? walk(source) : List.of("")) {
        copyFile(source, path, Path.of(to));
      }
      return null;
    }, false);
  }

  @Override
  public Future<Void> copy(String from, List<String> paths, String to) {
    return vertx.executeBlocking(() -> {
      for (String path : paths) {
        copyFile(Path.of(from), path, Path.of(to));
      }
      return null;
    }, false);
  }

  List<String> walk(Path folder) throws IOException {
    try (Stream<Path> paths = Files.walk(folder)) {
      return paths.filter(path -> !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
          .map(path -> folder.relativize(path).toString().replace('\\', '/'))
          .sorted()
          .toList();
    }
  }

  private void copyFile(Path from, String path, Path to) throws IOException {
    Path copy = path.isEmpty() ? to : to.resolve(path);
    Files.createDirectories(copy.toAbsolutePath().getParent());
    Files.copy(path.isEmpty() ? from : from.resolve(path), copy, LinkOption.NOFOLLOW_LINKS,
        StandardCopyOption.REPLACE_EXISTING);
  }

  private List<PathMatcher> matchers(Stream<String> globs) {
    return globs.map(glob -> FileSystems.getDefault().getPathMatcher("glob:" + glob)).toList();
  }

  private boolean matches(List<PathMatcher> matchers, String path) {
    Path file = Path.of(path);
    return matchers.stream().anyMatch(matcher -> matcher.matches(file));
  }
}
