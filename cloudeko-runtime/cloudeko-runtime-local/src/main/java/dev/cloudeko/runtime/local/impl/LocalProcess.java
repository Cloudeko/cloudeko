package dev.cloudeko.runtime.local.impl;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

final class LocalProcess {

  private final Vertx vertx;

  LocalProcess(Vertx vertx) {
    this.vertx = vertx;
  }

  Future<Integer> run(List<String> command, String folder, Map<String, String> environment, String log) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(new File(folder))
        .redirectErrorStream(true)
        .redirectOutput(new File(log));
    builder.environment().putAll(environment);
    return start(builder).compose(process -> Future.fromCompletionStage(process.onExit(), vertx
        .getOrCreateContext())).map(Process::exitValue);
  }

  Future<Buffer> read(List<String> command, String folder) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(new File(folder)).redirectError(
        ProcessBuilder.Redirect.DISCARD);
    return start(builder).compose(process -> vertx.executeBlocking(() -> readOutput(process, command, folder),
        false));
  }

  private Future<Process> start(ProcessBuilder builder) {
    try {
      return Future.succeededFuture(builder.start());
    } catch (IOException e) {
      return Future.failedFuture(new IOException(builder.command().getFirst() + " cannot run in " + builder
          .directory() + ": " + e.getMessage(), e));
    }
  }

  private Buffer readOutput(Process process, List<String> command, String folder) throws IOException,
      InterruptedException {
    try (InputStream output = process.getInputStream()) {
      Buffer read = Buffer.buffer(output.readAllBytes());
      int exitCode = process.waitFor();
      if (exitCode != 0) {
        throw new IOException(String.join(" ", command) + " exited with code " + exitCode + " in " + folder + ".");
      }
      return read;
    }
  }
}
