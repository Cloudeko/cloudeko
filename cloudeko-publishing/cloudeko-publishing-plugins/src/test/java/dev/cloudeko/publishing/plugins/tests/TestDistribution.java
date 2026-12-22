package dev.cloudeko.publishing.plugins.tests;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

final class TestDistribution {

  private static final List<String> BINARIES = List.of("cloudeko", "cloudeko-supervisor", "cloudeko-artifacts",
      "cloudeko-kms");

  private final Path folder;

  TestDistribution(Path folder) {
    this.folder = folder;
  }

  String getFolder() {
    return folder.toString();
  }

  TestDistribution write(String extension) throws IOException {
    Files.createDirectories(folder.resolve("bin"));
    for (String binary : BINARIES) {
      writeExecutable(folder.resolve("bin/" + binary + extension), "binary " + binary + extension);
    }
    writeExecutable(folder.resolve("cloudeko"), "#!/bin/sh\nexec bin/cloudeko \"$@\"\n");
    Files.writeString(folder.resolve("cloudeko.ps1"), "& bin/cloudeko.exe @args\n");
    Files.writeString(folder.resolve("services.yaml"), "services: [supervisor, artifacts, kms]\n");
    return this;
  }

  private void writeExecutable(Path file, String content) throws IOException {
    Files.writeString(file, content);
    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
  }
}
