package dev.cloudeko.runtime.supervisor.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.supervisor.WorkloadSpecification;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystem;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

final class WorkloadFolder {

  private final FileSystem fileSystem;
  private final Path projectFolder;
  private final String environmentFolder;
  private final String runtimeFolder;

  WorkloadFolder(Vertx vertx, String projectFolder, String environmentFolder, String runtimeFolder) {
    this.fileSystem = vertx.fileSystem();
    this.projectFolder = Path.of(projectFolder);
    this.environmentFolder = environmentFolder;
    this.runtimeFolder = runtimeFolder;
  }

  String data(ResourceAddress address) {
    return environmentFolder + "/workloads/" + address.getName();
  }

  String runtime(ResourceAddress address) {
    return runtimeFolder + "/" + address.getName();
  }

  String working(ResourceAddress address, WorkloadSpecification keys) {
    return keys.getDir() == null ? data(address) : projectFolder.resolve(keys.getDir()).normalize().toString();
  }

  String socket(ResourceAddress address, WorkloadSpecification keys) {
    return Path.of(working(address, keys)).resolve(keys.getReady().getSocket()).toString();
  }

  Future<Void> create(ResourceAddress address) {
    return fileSystem.mkdirs(data(address)).compose(_ -> fileSystem.mkdirs(runtime(address)));
  }

  Future<Void> deleteRuntime(ResourceAddress address) {
    return fileSystem.deleteRecursive(runtime(address))
        .recover(this::ignoreAbsent)
        .compose(_ -> fileSystem.delete(runtimeFolder))
        .recover(this::ignoreAbsent);
  }

  Future<Void> delete(ResourceAddress address) {
    return deleteRuntime(address).compose(_ -> fileSystem.deleteRecursive(data(address)))
        .recover(this::ignoreAbsent)
        .compose(_ -> fileSystem.delete(environmentFolder + "/workloads"))
        .recover(this::ignoreAbsent);
  }

  private Future<Void> ignoreAbsent(Throwable failure) {
    return failure.getCause() instanceof NoSuchFileException || failure
        .getCause() instanceof DirectoryNotEmptyException ? Future.succeededFuture() : Future.failedFuture(failure);
  }
}
