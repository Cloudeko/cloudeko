package dev.cloudeko.common;

import dev.cloudeko.common.impl.JsonFileImpl;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;

/**
 * A file with one JSON object. A write goes to a temporary file beside it, which then replaces the file, so a reader
 * never sees a partial write.
 */
public interface JsonFile {

  static JsonFile create(Vertx vertx, String path) {
    return new JsonFileImpl(vertx.fileSystem(), path);
  }

  String getPath();

  /**
   * Reads the object.
   *
   * @return the object, or {@code null} when the file is missing
   */
  Future<JsonObject> read();

  /**
   * Writes an object, pretty printed, and creates the folder of the file when it is missing.
   */
  Future<Void> write(JsonObject json);
}
