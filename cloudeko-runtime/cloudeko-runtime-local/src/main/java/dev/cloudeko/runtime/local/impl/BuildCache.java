package dev.cloudeko.runtime.local.impl;

import dev.cloudeko.common.FileSet;
import dev.cloudeko.common.JsonFile;
import dev.cloudeko.model.ResourceAddress;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

final class BuildCache {

  static final int KEPT_RUNS = 5;

  private final Vertx vertx;
  private final FileSystem fileSystem;
  private final FileSet files;
  private final String cacheFolder;
  private final String folder;
  private final String environmentsFolder;

  BuildCache(Vertx vertx, FileSet files, String dataFolder) {
    this.vertx = vertx;
    this.fileSystem = vertx.fileSystem();
    this.files = files;
    this.cacheFolder = dataFolder + "/cache";
    this.folder = cacheFolder + "/builds";
    this.environmentsFolder = dataFolder + "/environments";
  }

  String entry(String key) {
    return folder + "/" + key.substring(key.indexOf(':') + 1);
  }

  Future<JsonObject> find(String key) {
    String entry = entry(key);
    return fileSystem.exists(entry).compose(exists -> exists ? JsonFile.create(vertx, entry + ".json").read()
        : Future.succeededFuture());
  }

  Future<Void> keep(ResourceAddress address, String key, String directory, List<String> outputs, String digest) {
    String entry = entry(key);
    JsonObject run = new JsonObject().put("build", address.toString())
        .put("time", System.currentTimeMillis())
        .put("digest", digest);
    return fileSystem.exists(entry)
        .compose(exists -> exists ? fileSystem.deleteRecursive(entry) : Future.succeededFuture())
        .compose(_ -> files.copy(directory, outputs, entry))
        .compose(_ -> JsonFile.create(vertx, entry + ".json").write(run))
        .compose(_ -> deleteRuns(address, KEPT_RUNS));
  }

  Future<Void> delete(ResourceAddress address) {
    return deleteRuns(address, 0).compose(_ -> fileSystem.delete(folder))
        .recover(this::ignoreAbsent)
        .compose(_ -> fileSystem.delete(cacheFolder))
        .recover(this::ignoreAbsent);
  }

  private Future<Void> deleteRuns(ResourceAddress address, int kept) {
    Future<List<String>> paths = fileSystem.exists(folder)
        .compose(exists -> exists ? fileSystem.readDir(folder, ".*\\.json") : Future.succeededFuture(List.<String> of()));
    Future<List<JsonObject>> runs = paths.compose(found -> Future.all(found.stream()
        .map(path -> JsonFile.create(vertx, path).read().map(read -> read == null ? null
            : read.copy().put("entry", path.substring(0, path.length() - ".json".length()))))
        .toList())).map(all -> all.<JsonObject> list()
            .stream()
            .filter(read -> read != null && address.toString().equals(read.getString("build")))
            .sorted(Comparator.comparingLong((JsonObject read) -> read.getLong("time")).reversed())
            .skip(kept)
            .toList());
    Future<String> used = runs.compose(_ -> readWorkloads());
    return used.compose(workloads -> Future.all(runs.result()
        .stream()
        .map(old -> old.getString("entry"))
        .filter(entry -> !workloads.contains(Path.of(entry).getFileName().toString()))
        .map(entry -> fileSystem.deleteRecursive(entry).compose(_ -> fileSystem.delete(entry + ".json")))
        .toList())).mapEmpty();
  }

  private Future<String> readWorkloads() {
    Future<List<String>> environments = fileSystem.exists(environmentsFolder).compose(exists -> exists ? fileSystem
        .readDir(environmentsFolder) : Future.succeededFuture(List.<String> of()));
    return environments.compose(found -> Future.all(found.stream()
        .map(environment -> JsonFile.create(vertx, environment + "/state.json").read())
        .toList())).map(states -> states.<JsonObject> list()
            .stream()
            .filter(Objects::nonNull)
            .flatMap(state -> state.getJsonObject("resources", new JsonObject()).stream())
            .map(resource -> (JsonObject) resource.getValue())
            .filter(resource -> "workloads".equals(resource.getString("type")))
            .map(JsonObject::encode)
            .reduce("", String::concat));
  }

  private Future<Void> ignoreAbsent(Throwable failure) {
    return failure.getCause() instanceof NoSuchFileException || failure
        .getCause() instanceof DirectoryNotEmptyException ? Future.succeededFuture() : Future.failedFuture(failure);
  }
}
