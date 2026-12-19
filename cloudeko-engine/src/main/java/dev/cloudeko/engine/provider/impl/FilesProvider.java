package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.util.Set;

/**
 * Writes the content of each file under its name into {@code files/<RESOURCE>/} of the data folder. A new name
 * replaces the file of the old one.
 */
public final class FilesProvider implements Provider {

  private final FileSystem fileSystem;
  private final FileDigests digests;
  private final String folder;

  public FilesProvider(FileSystem fileSystem, String dataFolder) {
    this.fileSystem = fileSystem;
    this.digests = new FileDigests(fileSystem);
    this.folder = dataFolder + "/files";
  }

  @Override
  public Future<TypeSchema> getSchema() {
    return Future.succeededFuture(new SchemaFile("files").read());
  }

  @Override
  public Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys) {
    JsonObject attributes = new JsonObject();
    if (keys.containsKey("name")) {
      String name = keys.getString("name");
      if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) {
        return Future.failedFuture(new IllegalStateException(address + " has the name '" + name
            + "', which is not the name of a file."));
      }
      attributes.put("path", folder + "/" + address.substring("files.".length()) + "/" + name);
    }
    if (keys.containsKey("content")) {
      attributes.put("digest", digests.digest(Buffer.buffer(keys.getString("content"))));
    }
    if (prior == null) {
      return Future.succeededFuture(new PlannedChange(ChangeAction.CREATE, attributes));
    }
    return Future.succeededFuture(changedKeys.isEmpty() ? new PlannedChange(null, prior)
        : new PlannedChange(ChangeAction.UPDATE, attributes));
  }

  @Override
  public Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys) {
    String resourceFolder = folder + "/" + address.substring("files.".length());
    String path = resourceFolder + "/" + keys.getString("name");
    Buffer content = Buffer.buffer(keys.getString("content"));
    Future<Void> removed = prior == null || prior.getString("path").equals(path) ? Future.succeededFuture()
        : delete(address, prior);
    return removed.compose(_ -> fileSystem.mkdirs(resourceFolder)).compose(_ -> fileSystem.writeFile(path, content))
        .map(_ -> new JsonObject().put("path", path).put("digest", digests.digest(content)));
  }

  @Override
  public Future<JsonObject> read(String address, JsonObject prior) {
    return fileSystem.exists(prior.getString("path")).map(exists -> exists ? prior : null);
  }

  @Override
  public Future<Void> delete(String address, JsonObject prior) {
    String path = prior.getString("path");
    return fileSystem.exists(path).compose(exists -> exists ? fileSystem.delete(path) : Future.succeededFuture());
  }
}
