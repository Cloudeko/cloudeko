package dev.cloudeko.runtime.local.impl;

import dev.cloudeko.common.FileSet;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.local.BuildType;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

final class BuildFileLister {

  private final Vertx vertx;
  private final FileSet files;
  private final LocalProcess localProcess;

  BuildFileLister(Vertx vertx, FileSet files, LocalProcess localProcess) {
    this.vertx = vertx;
    this.files = files;
    this.localProcess = localProcess;
  }

  Future<List<String>> listInputs(String folder, List<String> globs) {
    List<String> listed = globs.stream().filter(glob -> !glob.equals(BuildType.DEFAULT_INPUTS)).toList();
    boolean hasDefault = listed.size() < globs.size();
    Future<List<String>> tracked = hasDefault ? listTracked(folder) : Future.succeededFuture(List.of());
    Future<List<String>> matched = tracked.compose(_ -> listed.stream().anyMatch(glob -> !glob.startsWith("!"))
        ? files.list(folder, listed)
        : Future.succeededFuture(List.of()));
    return matched.map(_ -> {
      TreeSet<String> inputs = new TreeSet<>(tracked.result());
      inputs.addAll(matched.result());
      List<String> excluded = new ArrayList<>(List.of("**"));
      listed.stream().filter(glob -> glob.startsWith("!")).forEach(excluded::add);
      return files.select(List.copyOf(inputs), excluded);
    });
  }

  Future<List<String>> listOutputs(ResourceAddress address, String folder, List<String> globs) {
    return files.list(folder, globs).compose(outputs -> {
      for (String glob : globs) {
        if (!glob.startsWith("!") && files.select(outputs, List.of(glob)).isEmpty()) {
          return Future.failedFuture(new FileNotFoundException(address + " made no file for its output " + glob
              + " in " + folder + "."));
        }
      }
      return Future.succeededFuture(outputs);
    });
  }

  private Future<List<String>> listTracked(String folder) {
    List<String> command = List.of("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard");
    Future<Buffer> output = localProcess.read(command, folder).recover(failure -> Future.failedFuture(
        new IllegalStateException("git cannot list the tracked files in " + folder + ", the default inputs of a "
            + "build. Set inputs on the build to list them: " + failure.getMessage(), failure)));
    return output.compose(listed -> vertx.executeBlocking(() -> List.of(listed.toString().split("\0")).stream()
        .filter(path -> !path.isEmpty() && Files.exists(Path.of(folder, path), LinkOption.NOFOLLOW_LINKS))
        .distinct()
        .toList(), false));
  }
}
