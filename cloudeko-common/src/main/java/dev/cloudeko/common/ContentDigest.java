package dev.cloudeko.common;

import dev.cloudeko.common.impl.ContentDigestImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import java.util.List;

/**
 * A SHA-256 digest, written as {@code sha256:} followed by 64 lowercase hexadecimal digits. The digest of several files
 * is the digest of one line per file, {@code <PATH>\0<DIGEST>\n}, in their order. The digest of a symbolic link is the
 * digest of the path it points to. It hashes files on a worker thread.
 */
public interface ContentDigest {

  static ContentDigest create(Vertx vertx) {
    return new ContentDigestImpl(vertx);
  }

  String digest(Buffer content);

  /**
   * Hashes a file, or every file below a folder in path order.
   *
   * @return the digest
   */
  Future<String> digest(String path);

  /**
   * Hashes files below a folder, in the order given.
   *
   * @param paths paths relative to the folder
   * @return the digest
   */
  Future<String> digest(String folder, List<String> paths);
}
