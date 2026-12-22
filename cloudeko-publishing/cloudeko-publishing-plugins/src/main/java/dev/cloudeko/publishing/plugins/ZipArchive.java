package dev.cloudeko.publishing.plugins;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class ZipArchive implements Archive {

  @Override
  public String getExtension() {
    return ".zip";
  }

  @Override
  public void write(Path folder, Path archive) throws IOException {
    try (OutputStream file = Files.newOutputStream(archive); ZipOutputStream zip = new ZipOutputStream(file)) {
      for (Path path : list(folder)) {
        ZipEntry entry = new ZipEntry(name(folder, path));
        entry.setLastModifiedTime(FileTime.from(Files.getLastModifiedTime(path).toInstant()));
        zip.putNextEntry(entry);
        if (!Files.isDirectory(path)) {
          Files.copy(path, zip);
        }
        zip.closeEntry();
      }
    }
  }
}
