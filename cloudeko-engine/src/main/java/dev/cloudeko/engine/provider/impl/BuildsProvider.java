package dev.cloudeko.engine.provider.impl;

import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import dev.cloudeko.engine.provider.internal.Provider;
import dev.cloudeko.engine.provider.internal.TypeSchema;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Runs the command of a build in its folder when the files it watches or its command changed, and keeps its output in
 * {@code builds/<NAME>.log} of the data folder. Its {@code sources} attribute is the digest of the watched files and
 * the command.
 */
public final class BuildsProvider implements Provider {

  private final Vertx vertx;
  private final FileDigests digests;
  private final String projectFolder;
  private final String logFolder;

  public BuildsProvider(Vertx vertx, String projectFolder, String dataFolder) {
    this.vertx = vertx;
    this.digests = new FileDigests(vertx.fileSystem());
    this.projectFolder = projectFolder;
    this.logFolder = dataFolder + "/builds";
  }

  @Override
  public Future<TypeSchema> getSchema() {
    return Future.succeededFuture(new SchemaFile("builds").read());
  }

  @Override
  public Future<PlannedChange> plan(String address, JsonObject prior, JsonObject keys, Set<String> changedKeys) {
    if (!keys.containsKey("dir") || !keys.containsKey("watch") || !keys.containsKey("command") || !keys.containsKey(
        "output")) {
      return Future.succeededFuture(new PlannedChange(prior == null ? ChangeAction.CREATE : ChangeAction.UPDATE,
          new JsonObject()));
    }
    String folder = Path.of(projectFolder).resolve(keys.getString("dir")).normalize().toString();
    return digestSources(folder, keys).map(sources -> {
      JsonObject attributes = new JsonObject().put("output", Path.of(folder).resolve(keys.getString("output"))
          .normalize().toString()).put("sources", sources);
      if (prior == null) {
        return new PlannedChange(ChangeAction.CREATE, attributes);
      }
      return sources.equals(prior.getString("sources")) && changedKeys.isEmpty() ? new PlannedChange(null, prior)
          : new PlannedChange(ChangeAction.UPDATE, attributes);
    });
  }

  @Override
  public Future<JsonObject> apply(String address, JsonObject prior, JsonObject keys) {
    String folder = Path.of(projectFolder).resolve(keys.getString("dir")).normalize().toString();
    String output = Path.of(folder).resolve(keys.getString("output")).normalize().toString();
    String log = logFolder + "/" + address.substring("builds.".length()) + ".log";
    List<String> command = keys.getJsonArray("command").stream().map(String.class::cast).toList();
    return vertx.fileSystem().mkdirs(logFolder).compose(_ -> run(command, folder, log)).compose(exitCode -> exitCode == 0
        ? digestSources(folder, keys)
        : Future.failedFuture(new IllegalStateException(command.getFirst() + " exited with code " + exitCode
            + ", and its output is in " + log + ".")))
        .compose(sources -> digests.digestFile(output).map(
            digest -> new JsonObject().put("output", output).put("digest", digest).put("sources", sources)));
  }

  @Override
  public Future<JsonObject> read(String address, JsonObject prior) {
    return vertx.fileSystem().exists(prior.getString("output")).map(exists -> exists ? prior : null);
  }

  @Override
  public Future<Void> delete(String address, JsonObject prior) {
    return Future.succeededFuture();
  }

  private Future<String> digestSources(String folder, JsonObject keys) {
    JsonArray command = keys.getJsonArray("command");
    return digests.digestFolder(folder, keys.getJsonArray("watch").stream().map(String.class::cast).toList()).map(
        files -> digests.digest(Buffer.buffer(files + "\n" + command.encode())));
  }

  /**
   * Runs a command in a folder with its output in a log file.
   *
   * @return its exit code
   */
  private Future<Integer> run(List<String> command, String folder, String log) {
    Process process;
    try {
      process = new ProcessBuilder(command).directory(new File(folder)).redirectErrorStream(true).redirectOutput(
          new File(log)).start();
    } catch (IOException e) {
      return Future.failedFuture(new IllegalStateException(command.getFirst() + " cannot run in " + folder + ": " + e
          .getMessage(), e));
    }
    return Future.fromCompletionStage(process.onExit(), vertx.getOrCreateContext()).map(Process::exitValue);
  }
}
