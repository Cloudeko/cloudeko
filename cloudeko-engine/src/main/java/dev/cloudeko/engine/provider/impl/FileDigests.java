package dev.cloudeko.engine.provider.impl;

import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * The sha256 digests of content, of a file, and of the files of a folder that globs match.
 */
final class FileDigests {

  private final FileSystem fileSystem;

  FileDigests(FileSystem fileSystem) {
    this.fileSystem = fileSystem;
  }

  /**
   * @return {@code sha256:} and the hex digest
   */
  String digest(Buffer content) {
    try {
      return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes()));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  Future<String> digestFile(String file) {
    return fileSystem.readFile(file).map(this::digest);
  }

  /**
   * Digests the files below a folder whose paths, relative to it, match a glob: one line for each, sorted by path,
   * with its path and its digest.
   */
  Future<String> digestFolder(String folder, List<String> globs) {
    List<PathMatcher> matchers = globs.stream().map(glob -> FileSystems.getDefault().getPathMatcher("glob:" + glob))
        .toList();
    return listFiles(folder).compose(files -> digestFiles(folder, files.stream().map(file -> Path.of(folder)
        .relativize(Path.of(file))).filter(path -> matchers.stream().anyMatch(matcher -> matcher.matches(path)))
        .map(path -> path.toString().replace('\\', '/')).sorted().toList()));
  }

  private Future<String> digestFiles(String folder, List<String> paths) {
    return Future.all(paths.stream().map(path -> digestFile(folder + "/" + path)).toList()).map(fileDigests -> {
      Buffer lines = Buffer.buffer();
      for (int index = 0; index < paths.size(); index++) {
        lines.appendString(paths.get(index) + "\0" + fileDigests.resultAt(index) + "\n");
      }
      return digest(lines);
    });
  }

  private Future<List<String>> listFiles(String folder) {
    return fileSystem.readDir(folder).compose(entries -> Future.all(entries.stream().map(this::listEntry).toList()))
        .map(listed -> {
          List<String> files = new ArrayList<>();
          for (int index = 0; index < listed.size(); index++) {
            files.addAll(listed.<List<String>> resultAt(index));
          }
          return files;
        });
  }

  private Future<List<String>> listEntry(String entry) {
    return fileSystem.lprops(entry).compose(properties -> properties.isDirectory() ? listFiles(entry)
        : Future.succeededFuture(properties.isRegularFile() ? List.of(entry) : List.of()));
  }
}
