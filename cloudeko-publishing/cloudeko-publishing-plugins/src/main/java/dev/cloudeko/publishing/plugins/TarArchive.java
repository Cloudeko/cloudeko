package dev.cloudeko.publishing.plugins;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.util.zip.GZIPOutputStream;

final class TarArchive implements Archive {

  private static final int BLOCK = 512;
  private static final int NAME_LENGTH = 100;
  private static final int EXTENDED_HEADER_MODE = 0b110_100_100;

  @Override
  public String getExtension() {
    return ".tar.gz";
  }

  @Override
  public void write(Path folder, Path archive) throws IOException {
    try (OutputStream file = Files.newOutputStream(archive); OutputStream tar = new GZIPOutputStream(file)) {
      for (Path path : list(folder)) {
        writeEntry(tar, name(folder, path), path);
      }
      tar.write(new byte[BLOCK * 2]);
    }
  }

  private void writeEntry(OutputStream tar, String name, Path path) throws IOException {
    PosixFileAttributes attributes = Files.readAttributes(path, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    String link = attributes.isSymbolicLink() ? Files.readSymbolicLink(path).toString() : "";
    char type = attributes.isSymbolicLink() ? '2' : attributes.isDirectory() ? '5' : '0';
    long size = type == '0' ? attributes.size() : 0;
    writeExtendedHeader(tar, name, link);
    tar.write(header(name, mode(attributes), size, attributes.lastModifiedTime().toMillis() / 1000, type, link));
    if (type == '0') {
      Files.copy(path, tar);
      tar.write(new byte[padding(size)]);
    }
  }

  private void writeExtendedHeader(OutputStream tar, String name, String link) throws IOException {
    if (name.getBytes(StandardCharsets.UTF_8).length <= NAME_LENGTH
        && link.getBytes(StandardCharsets.UTF_8).length <= NAME_LENGTH) {
      return;
    }
    byte[] extended = extendedHeader(name, link);
    tar.write(header("PaxHeader", EXTENDED_HEADER_MODE, extended.length, 0, 'x', ""));
    tar.write(extended);
    tar.write(new byte[padding(extended.length)]);
  }

  private byte[] extendedHeader(String name, String link) {
    StringBuilder records = new StringBuilder(record("path", name));
    if (!link.isEmpty()) {
      records.append(record("linkpath", link));
    }
    return records.toString().getBytes(StandardCharsets.UTF_8);
  }

  private String record(String key, String value) {
    int length = key.getBytes(StandardCharsets.UTF_8).length + value.getBytes(StandardCharsets.UTF_8).length + 3;
    int total = length + String.valueOf(length).length();
    if (String.valueOf(total).length() > String.valueOf(length).length()) {
      total++;
    }
    return total + " " + key + "=" + value + "\n";
  }

  private int mode(PosixFileAttributes attributes) {
    int mode = 0;
    for (PosixFilePermission permission : attributes.permissions()) {
      mode |= 1 << (8 - permission.ordinal());
    }
    return mode;
  }

  private int padding(long size) {
    return (int) ((BLOCK - size % BLOCK) % BLOCK);
  }

  private byte[] header(String name, int mode, long size, long time, char type, String link) {
    byte[] header = new byte[BLOCK];
    put(header, 0, NAME_LENGTH, name.getBytes(StandardCharsets.UTF_8));
    put(header, 100, 8, octal(mode, 7));
    put(header, 108, 8, octal(0, 7));
    put(header, 116, 8, octal(0, 7));
    put(header, 124, 12, octal(size, 11));
    put(header, 136, 12, octal(time, 11));
    put(header, 148, 8, "        ".getBytes(StandardCharsets.US_ASCII));
    header[156] = (byte) type;
    put(header, 157, NAME_LENGTH, link.getBytes(StandardCharsets.UTF_8));
    put(header, 257, 6, "ustar\0".getBytes(StandardCharsets.US_ASCII));
    put(header, 263, 2, "00".getBytes(StandardCharsets.US_ASCII));
    long checksum = 0;
    for (byte value : header) {
      checksum += value & 0xff;
    }
    put(header, 148, 8, (String.format("%06o", checksum) + "\0 ").getBytes(StandardCharsets.US_ASCII));
    return header;
  }

  private byte[] octal(long value, int digits) {
    return (String.format("%0" + digits + "o", value) + "\0").getBytes(StandardCharsets.US_ASCII);
  }

  private void put(byte[] header, int offset, int length, byte[] value) {
    System.arraycopy(value, 0, header, offset, Math.min(length, value.length));
  }
}
