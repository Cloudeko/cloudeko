package dev.cloudeko.runtime.local.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.CommandPath;
import dev.cloudeko.runtime.local.BuildSpecification;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.file.FileSystem;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BuildRun {

  private final Vertx vertx;
  private final LocalProcess localProcess;
  private final CommandPath commandPath;
  private final String logFolder;

  BuildRun(Vertx vertx, LocalProcess localProcess, CommandPath commandPath, String logFolder) {
    this.vertx = vertx;
    this.localProcess = localProcess;
    this.commandPath = commandPath;
    this.logFolder = logFolder;
  }

  Future<Void> run(ResourceAddress address, String directory, BuildSpecification keys) {
    String log = logFolder + "/" + address.getName() + ".log";
    List<String> command = keys.getCommand();
    Map<String, String> environment = new LinkedHashMap<>(keys.getEnv());
    environment.put("PATH", commandPath.getVariable(keys.getPath()));
    Future<List<String>> resolved = commandPath.find(command.getFirst(), keys.getPath()).map(program -> {
      List<String> arguments = new ArrayList<>(command);
      arguments.set(0, program);
      return arguments;
    });
    return resolved.compose(_ -> vertx.fileSystem().mkdirs(logFolder))
        .compose(_ -> localProcess.run(resolved.result(), directory, environment, log))
        .compose(exitCode -> exitCode == 0 ? Future.succeededFuture()
            : Future.failedFuture(new IllegalStateException(address + " failed: " + command.getFirst()
                + " exited with code " + exitCode + ". Its output is in " + log + ".")));
  }

  Future<Void> deleteLog(ResourceAddress address) {
    FileSystem fileSystem = vertx.fileSystem();
    return fileSystem.delete(logFolder + "/" + address.getName() + ".log")
        .recover(this::ignoreAbsent)
        .compose(_ -> fileSystem.delete(logFolder))
        .recover(this::ignoreAbsent);
  }

  private Future<Void> ignoreAbsent(Throwable failure) {
    return failure.getCause() instanceof NoSuchFileException || failure
        .getCause() instanceof DirectoryNotEmptyException ? Future.succeededFuture() : Future.failedFuture(failure);
  }
}
