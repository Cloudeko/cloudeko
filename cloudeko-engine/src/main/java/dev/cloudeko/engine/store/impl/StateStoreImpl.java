package dev.cloudeko.engine.store.impl;

import dev.cloudeko.engine.Target;
import dev.cloudeko.engine.store.internal.ResourceState;
import dev.cloudeko.engine.store.internal.State;
import dev.cloudeko.engine.store.internal.StateStore;
import io.vertx.core.Future;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.file.AsyncFile;
import io.vertx.core.file.AsyncFileLock;
import io.vertx.core.file.CopyOptions;
import io.vertx.core.file.FileSystem;
import io.vertx.core.file.OpenOptions;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import java.nio.channels.OverlappingFileLockException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class StateStoreImpl implements StateStore {

  private final FileSystem fileSystem;
  private final String folder;
  private final String file;
  private final String application;
  private final String version;
  private final Target target;

  public StateStoreImpl(FileSystem fileSystem, String folder, String application, String version, Target target) {
    this.fileSystem = fileSystem;
    this.folder = folder;
    this.file = folder + "/state.json";
    this.application = application;
    this.version = version;
    this.target = target;
  }

  @Override
  public Future<State> read() {
    return fileSystem.exists(file).compose(exists -> exists ? fileSystem.readFile(file) : Future.<Buffer> succeededFuture())
        .compose(content -> content == null ? Future.succeededFuture(new State(0, Map.of())) : parse(content));
  }

  @Override
  public Future<AsyncFile> lock() {
    String lock = folder + "/state.lock";
    return fileSystem.mkdirs(folder).compose(_ -> fileSystem.open(lock, new OpenOptions().setWrite(true)))
        .compose(opened -> {
          AsyncFileLock held;
          try {
            held = opened.tryLock();
          } catch (OverlappingFileLockException e) {
            held = null;
          }
          if (held == null) {
            return opened.close().transform(_ -> Future.failedFuture(new IllegalStateException(
                "Another apply holds the lock " + lock + ".")));
          }
          return Future.succeededFuture(opened);
        });
  }

  @Override
  public Future<Void> write(State state) {
    JsonObject resources = new JsonObject();
    state.resourcesByAddress().forEach((address, resource) -> resources.put(address, new JsonObject().put("type",
        resource.section()).put("keys", new JsonObject(new LinkedHashMap<>(resource.keyDigests()))).put(
            "attributes", resource.attributes())));
    JsonObject json = new JsonObject().put("serial", state.serial()).put("app", new JsonObject().put("name", application)
        .put("version", version)).put("target", new JsonObject(new LinkedHashMap<>(target.getLabels()))).put(
            "resources", resources);
    String temporary = file + ".tmp";
    return fileSystem.mkdirs(folder).compose(_ -> fileSystem.writeFile(temporary, json.toBuffer())).compose(
        _ -> fileSystem.move(temporary, file, new CopyOptions().setAtomicMove(true).setReplaceExisting(true)));
  }

  private Future<State> parse(Buffer content) {
    JsonObject json;
    try {
      json = new JsonObject(content);
    } catch (DecodeException e) {
      return Future.failedFuture(new IllegalStateException(file + " is not JSON: " + e.getMessage(), e));
    }
    String name = json.getJsonObject("app").getString("name");
    Target written = new Target();
    json.getJsonObject("target").forEach(label -> written.addLabel(label.getKey(), (String) label.getValue()));
    if (!name.equals(application) || !written.equals(target)) {
      return Future.failedFuture(new IllegalStateException(file + " holds " + name + " for the target " + written
          + ", not " + application + " for the target " + target + "."));
    }
    Map<String, ResourceState> resources = new LinkedHashMap<>();
    json.getJsonObject("resources").forEach(entry -> {
      JsonObject resource = (JsonObject) entry.getValue();
      Map<String, String> digests = new LinkedHashMap<>();
      resource.getJsonObject("keys").forEach(key -> digests.put(key.getKey(), (String) key.getValue()));
      resources.put(entry.getKey(), new ResourceState(resource.getString("type"), digests, resource.getJsonObject(
          "attributes")));
    });
    return Future.succeededFuture(new State(json.getLong("serial"), resources));
  }
}
