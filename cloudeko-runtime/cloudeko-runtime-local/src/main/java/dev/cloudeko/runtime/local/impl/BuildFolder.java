package dev.cloudeko.runtime.local.impl;

import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.local.BuildSpecification;
import io.vertx.core.Future;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BuildFolder {

  private final Path projectFolder;

  BuildFolder(String projectFolder) {
    this.projectFolder = Path.of(projectFolder).toAbsolutePath().normalize();
  }

  String resolve(BuildSpecification keys) {
    return projectFolder.resolve(keys.getDir()).normalize().toString();
  }

  Future<Map<String, String>> pack(ResourceAddress address, String directory, String entry, List<String> outputs) {
    Path folder = Path.of(directory);
    if (!folder.startsWith(projectFolder)) {
      return Future.failedFuture(new IllegalArgumentException(address + " has its dir " + directory
          + " outside the project folder, so a bundle cannot hold its outputs."));
    }
    Map<String, String> entries = new LinkedHashMap<>();
    outputs.forEach(output -> entries.put(projectFolder.relativize(folder.resolve(output)).toString().replace('\\',
        '/'), Path.of(entry).resolve(output).toString()));
    return Future.succeededFuture(entries);
  }
}
