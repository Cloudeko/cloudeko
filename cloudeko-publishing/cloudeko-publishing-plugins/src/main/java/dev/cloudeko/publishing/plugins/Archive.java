package dev.cloudeko.publishing.plugins;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

sealed interface Archive permits TarArchive, ZipArchive {

  String getExtension();

  void write(Path folder, Path archive) throws IOException;

  default List<Path> list(Path folder) throws IOException {
    try (Stream<Path> paths = Files.walk(folder)) {
      return paths.sorted().toList();
    }
  }

  default String name(Path folder, Path path) {
    String name = folder.getFileName() + "/" + folder.relativize(path).toString().replace('\\', '/');
    String trimmed = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
    return Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) ? trimmed + "/" : trimmed;
  }
}
