package dev.cloudeko.orchestrator.state;

import dev.cloudeko.common.JsonFile;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.Target;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.AsyncFile;
import io.vertx.core.file.AsyncFileLock;
import io.vertx.core.file.FileSystem;
import io.vertx.core.file.OpenOptions;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import java.nio.channels.OverlappingFileLockException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class StateStoreImpl implements StateStore {

  private final FileSystem fileSystem;
  private final JsonFile file;
  private final String folder;
  private final String application;
  private final String version;
  private final Target target;

  public StateStoreImpl(Vertx vertx, String folder, String application, String version, Target target) {
    this.fileSystem = vertx.fileSystem();
    this.file = JsonFile.create(vertx, folder + "/state.json");
    this.folder = folder;
    this.application = application;
    this.version = version;
    this.target = target;
  }

  @Override
  public Future<State> read() {
    return file.read()
        .recover(failure -> Future.failedFuture(failure instanceof DecodeException ? new IllegalStateException(file
            .getPath() + " is not JSON: " + failure.getMessage(), failure) : failure))
        .compose(json -> json == null ? Future.succeededFuture(new State(0, Map.of(), Map.of())) : parse(json));
  }

  @Override
  public Future<AsyncFile> lock() {
    String lock = folder + "/state.lock";
    Future<AsyncFile> opened = fileSystem.mkdirs(folder).compose(_ -> fileSystem.open(lock, new OpenOptions()
        .setWrite(true)));
    Future<AsyncFileLock> held = opened.map(open -> {
      try {
        return open.tryLock();
      } catch (OverlappingFileLockException e) {
        return null;
      }
    });
    return held.compose(fileLock -> fileLock != null ? Future.<Void> succeededFuture() : opened.result().close())
        .compose(_ -> held.result() != null ? Future.succeededFuture(opened.result())
            : Future.failedFuture(new IllegalStateException("Another apply holds the lock " + lock + ".")));
  }

  @Override
  public Future<Void> write(State state) {
    JsonObject resources = new JsonObject();
    state.resourcesByAddress().forEach((address, resource) -> resources.put(address.toString(), new JsonObject()
        .put("type", resource.section())
        .put("keys", new JsonObject(new LinkedHashMap<>(resource.keyDigests())))
        .put("shown", resource.shown())
        .put("attributes", resource.attributes())));
    JsonObject packages = new JsonObject();
    state.packagesByName().forEach((name, installed) -> packages.put(name, toJson(installed)));
    return file.write(new JsonObject()
        .put("serial", state.serial())
        .put("app", new JsonObject().put("name", application).put("version", version))
        .put("target", new JsonObject(new LinkedHashMap<>(target.getLabels())))
        .put("resources", resources)
        .put("packages", packages));
  }

  @Override
  public Future<Void> delete() {
    return fileSystem.exists(folder).compose(exists -> exists ? fileSystem.deleteRecursive(folder)
        : Future.succeededFuture());
  }

  private Future<State> parse(JsonObject json) {
    String name = json.getJsonObject("app").getString("name");
    Target written = new Target();
    json.getJsonObject("target").forEach(label -> written.addLabel(label.getKey(), (String) label.getValue()));
    if (!name.equals(application) || !written.equals(target)) {
      return Future.failedFuture(new IllegalStateException(file.getPath() + " holds " + name + " for the target "
          + written + ", not " + application + " for the target " + target + "."));
    }
    Map<ResourceAddress, ResourceState> resources = new LinkedHashMap<>();
    JsonObject entries = json.getJsonObject("resources");
    for (String address : entries.fieldNames()) {
      JsonObject resource = entries.getJsonObject(address);
      Map<String, String> digests = new LinkedHashMap<>();
      resource.getJsonObject("keys").forEach(key -> digests.put(key.getKey(), (String) key.getValue()));
      try {
        resources.put(new ResourceAddress(address), new ResourceState(resource.getString("type"), digests, resource
            .getJsonObject("shown"), resource.getJsonObject("attributes")));
      } catch (IllegalArgumentException e) {
        return Future.failedFuture(new IllegalStateException(file.getPath() + " holds " + e.getMessage(), e));
      }
    }
    Map<String, PackageState> packages = new LinkedHashMap<>();
    json.getJsonObject("packages", new JsonObject()).forEach(entry -> packages.put(entry.getKey(), fromJson(
        (JsonObject) entry.getValue())));
    return Future.succeededFuture(new State(json.getLong("serial"), resources, packages));
  }

  private JsonObject toJson(PackageState installed) {
    return installed == null ? null
        : new JsonObject()
            .put("version", installed.version())
            .put("url", installed.url())
            .put("digest", installed.digest())
            .put("previous", toJson(installed.previous()));
  }

  private PackageState fromJson(JsonObject json) {
    return json == null ? null
        : new PackageState(json.getString("version"), json.getString("url"), json.getString(
            "digest"), fromJson(json.getJsonObject("previous")));
  }
}
