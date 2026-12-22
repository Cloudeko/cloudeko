package dev.cloudeko.common.impl;

import dev.cloudeko.common.JsonFile;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.CopyOptions;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.nio.file.Path;

public final class JsonFileImpl implements JsonFile {

  private final FileSystem fileSystem;
  private final String path;

  public JsonFileImpl(FileSystem fileSystem, String path) {
    this.fileSystem = fileSystem;
    this.path = path;
  }

  @Override
  public String getPath() {
    return path;
  }

  @Override
  public Future<JsonObject> read() {
    return fileSystem.exists(path).compose(exists -> exists ? fileSystem.readFile(path).map(Buffer::toJsonObject)
        : Future.succeededFuture());
  }

  @Override
  public Future<Void> write(JsonObject json) {
    String temporary = path + ".tmp";
    Path parent = Path.of(path).toAbsolutePath().getParent();
    return fileSystem.mkdirs(parent.toString())
        .compose(_ -> fileSystem.writeFile(temporary, Buffer.buffer(json.encodePrettily() + "\n")))
        .compose(_ -> fileSystem.move(temporary, path, new CopyOptions().setReplaceExisting(true).setAtomicMove(
            true)));
  }
}
