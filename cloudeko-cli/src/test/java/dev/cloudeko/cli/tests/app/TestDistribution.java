package dev.cloudeko.cli.tests.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class TestDistribution {

  static final List<String> FILES = List.of("cloudeko", "cloudeko.ps1", "services.yaml", "bin/cloudeko",
      "bin/cloudeko-supervisor", "bin/cloudeko-artifacts", "bin/cloudeko-kms");

  private final Path folder;

  TestDistribution(Path folder) throws IOException {
    this.folder = folder;
    Files.createDirectories(folder.resolve("bin"));
    for (String file : FILES) {
      Files.writeString(folder.resolve(file), "the file " + file);
    }
  }

  Path getFolder() {
    return folder;
  }
}
