package dev.cloudeko.runtime;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The lookup of a command's program: first in the {@code path} folders of a workload or a build, then in the
 * {@code PATH} of this process. A program given as a path is never looked up. On Windows, a name without an
 * extension is also looked up with {@code .exe}, {@code .cmd}, and {@code .bat}.
 */
public final class CommandPath {

  private static final boolean IS_WINDOWS = File.separatorChar == '\\';

  private final Vertx vertx;

  public CommandPath(Vertx vertx) {
    this.vertx = vertx;
  }

  /**
   * @param folders the folders put before the {@code PATH} of this process
   * @return the value of {@code PATH} for the command
   */
  public String getVariable(List<String> folders) {
    List<String> entries = new ArrayList<>(folders);
    String inherited = System.getenv("PATH");
    if (inherited != null && !inherited.isEmpty()) {
      entries.add(inherited);
    }
    return String.join(File.pathSeparator, entries);
  }

  /**
   * Finds a program in the folders, then in the {@code PATH} of this process.
   *
   * @return a future that completes with the absolute path of the program, or fails with a
   * {@link java.io.FileNotFoundException} that names the program and the folders
   */
  public Future<String> find(String program, List<String> folders) {
    if (program.contains("/") || program.contains(File.separator)) {
      return Future.succeededFuture(Path.of(program).toAbsolutePath().toString());
    }
    String variable = getVariable(folders);
    return vertx.executeBlocking(() -> Stream.of(variable.split(File.pathSeparator))
        .filter(folder -> !folder.isEmpty())
        .flatMap(folder -> candidates(program).map(name -> Path.of(folder, name)))
        .filter(Files::isExecutable)
        .findFirst()
        .map(found -> found.toAbsolutePath().toString())
        .orElseThrow(() -> new FileNotFoundException("The program " + program + " is in none of the folders "
            + variable + ".")),
        false);
  }

  private Stream<String> candidates(String program) {
    return IS_WINDOWS && !program.contains(".") ? Stream.of(program, program + ".exe", program + ".cmd", program
        + ".bat") : Stream.of(program);
  }
}
