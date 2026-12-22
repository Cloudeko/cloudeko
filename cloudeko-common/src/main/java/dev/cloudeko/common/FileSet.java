package dev.cloudeko.common;

import dev.cloudeko.common.impl.FileSetImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.util.List;

/**
 * The files below a folder that globs choose. A glob matches a path relative to the folder, with {@code /} between its
 * parts, so {@code src/**} is every file below {@code src}. A glob that starts with {@code !} excludes the files it
 * matches. A symbolic link counts as one file, never as the files it points to. It walks folders on a worker thread.
 */
public interface FileSet {

  static FileSet create(Vertx vertx) {
    return new FileSetImpl(vertx);
  }

  /**
   * Lists the files below a folder that the globs choose.
   *
   * @return the paths relative to the folder, sorted
   */
  Future<List<String>> list(String folder, List<String> globs);

  /**
   * Selects the paths that match a glob and no glob that starts with {@code !}.
   *
   * @param paths paths relative to a folder
   * @return the selected paths, in their order
   */
  List<String> select(List<String> paths, List<String> globs);

  /**
   * Returns a digest of the size and modification time for each file. It never reads the content, so it misses a
   * write that keeps the size and falls within the time resolution of the file system.
   *
   * @param paths paths relative to the folder
   * @return {@code sha256:} and a hexadecimal digest, which changes when a file is added, removed, or written
   */
  Future<String> fingerprint(String folder, List<String> paths);

  /**
   * Copies a file, or a folder with every file below it, and keeps each symbolic link as a link. It replaces a file
   * that exists at the target path. Every folder it creates can be written, even when the source folder cannot.
   */
  Future<Void> copy(String from, String to);

  /**
   * Copies files from one folder to the same paths in another.
   *
   * @param paths paths relative to both folders
   */
  Future<Void> copy(String from, List<String> paths, String to);
}
