package dev.cloudeko.cli;

import dev.cloudeko.common.FileSet;
import dev.cloudeko.common.JsonFile;
import dev.cloudeko.publishing.BundleManifest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.CopyOptions;
import io.vertx.core.file.FileSystem;
import io.vertx.core.json.JsonObject;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class BundleReplacement {

  static final String STAGED = "bin.next";

  private static final List<String> LAUNCHERS = List.of("cloudeko", "cloudeko.ps1", "services.yaml");
  private static final Set<String> KEPT = Set.of("data", "bin", STAGED, "cloudeko", "cloudeko.ps1",
      "services.yaml");

  private final Vertx vertx;
  private final FileSystem fileSystem;
  private final FileSet fileSet;

  BundleReplacement(Vertx vertx) {
    this.vertx = vertx;
    this.fileSystem = vertx.fileSystem();
    this.fileSet = FileSet.create(vertx);
  }

  Future<Boolean> replace(String bundle, String folder) {
    Future<JsonObject> installed = JsonFile.create(vertx, folder + "/" + BundleManifest.FILE).read();
    Future<JsonObject> next = installed.compose(_ -> JsonFile.create(vertx, bundle + "/" + BundleManifest.FILE)
        .read());
    String staging = folder + "/" + STAGED;
    Future<Boolean> staged = next.compose(_ -> check(bundle, folder, next.result(), installed.result()))
        .compose(_ -> fileSystem.readDir(folder))
        .compose(entries -> Future.all(replaced(entries).stream().map(fileSystem::deleteRecursive).toList()))
        .compose(_ -> fileSystem.readDir(bundle))
        .compose(entries -> Future.all(replaced(entries).stream()
            .map(entry -> fileSet.copy(entry, folder + "/" + Path.of(entry).getFileName()))
            .toList()))
        .compose(_ -> Future.all(LAUNCHERS.stream()
            .map(name -> fileSet.copy(bundle + "/" + name, folder + "/" + name + ".next"))
            .toList()))
        .compose(_ -> Future.all(LAUNCHERS.stream()
            .map(name -> fileSystem.move(folder + "/" + name + ".next", folder + "/" + name, new CopyOptions()
                .setReplaceExisting(true)))
            .toList()))
        .map(_ -> !binaries(next.result()).equals(binaries(installed.result())));
    return staged.compose(isStaged -> isStaged ? fileSystem.exists(staging) : Future.succeededFuture(false))
        .compose(exists -> exists ? fileSystem.deleteRecursive(staging) : Future.succeededFuture())
        .compose(_ -> staged.result() ? fileSet.copy(bundle + "/bin", staging) : Future.succeededFuture())
        .map(_ -> staged.result());
  }

  private Map<String, String> binaries(JsonObject manifest) {
    return new BundleManifest(manifest).getFiles()
        .entrySet()
        .stream()
        .filter(entry -> entry.getKey().startsWith("bin/") || entry.getKey().equals("services.yaml"))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  private List<String> replaced(List<String> entries) {
    return entries.stream().filter(entry -> !KEPT.contains(Path.of(entry).getFileName().toString())).toList();
  }

  private Future<Void> check(String bundle, String folder, JsonObject next, JsonObject installed) {
    if (installed == null) {
      return Future.failedFuture(new IllegalArgumentException(folder + " is not a bundle, so a new bundle cannot replace "
          + "it. Run the launcher of a bundle."));
    }
    if (next == null) {
      return Future.failedFuture(new IllegalArgumentException(bundle + " is not a bundle: it has no "
          + BundleManifest.FILE + "."));
    }
    BundleManifest nextManifest = new BundleManifest(next);
    BundleManifest installedManifest = new BundleManifest(installed);
    if (!nextManifest.getApplication().equals(installedManifest.getApplication()) || !nextManifest.getTarget().equals(
        installedManifest.getTarget())) {
      return Future.failedFuture(new IllegalArgumentException(bundle + " is a bundle of " + nextManifest
          .getApplication() + " for " + nextManifest.getTarget() + ", and this one runs "
          + installedManifest
              .getApplication()
          + " for " + installedManifest.getTarget() + "."));
    }
    return Future.succeededFuture();
  }
}
