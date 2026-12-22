package dev.cloudeko.common.impl;

import dev.cloudeko.common.ContentDigest;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

public final class ContentDigestImpl implements ContentDigest {

  private final Vertx vertx;
  private final FileSetImpl files;

  public ContentDigestImpl(Vertx vertx) {
    this.vertx = vertx;
    this.files = new FileSetImpl(vertx);
  }

  @Override
  public String digest(Buffer content) {
    MessageDigest digest = newDigest();
    digest.update(content.getBytes());
    return format(digest);
  }

  @Override
  public Future<String> digest(String path) {
    return vertx.executeBlocking(() -> {
      Path file = Path.of(path);
      return Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS) ? digestFiles(file, files.walk(file))
          : digestFile(file);
    }, false);
  }

  @Override
  public Future<String> digest(String folder, List<String> paths) {
    return vertx.executeBlocking(() -> digestFiles(Path.of(folder), paths), false);
  }

  private String digestFiles(Path folder, List<String> paths) throws IOException {
    MessageDigest digest = newDigest();
    for (String path : paths) {
      digest.update((path + "\0" + digestFile(folder.resolve(path)) + "\n").getBytes(StandardCharsets.UTF_8));
    }
    return format(digest);
  }

  private String digestFile(Path file) throws IOException {
    MessageDigest digest = newDigest();
    if (Files.isSymbolicLink(file)) {
      digest.update(Files.readSymbolicLink(file).toString().getBytes(StandardCharsets.UTF_8));
      return format(digest);
    }
    try (InputStream input = Files.newInputStream(file)) {
      byte[] chunk = new byte[64 * 1024];
      for (int read = input.read(chunk); read >= 0; read = input.read(chunk)) {
        digest.update(chunk, 0, read);
      }
    }
    return format(digest);
  }

  private MessageDigest newDigest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("The JDK has no SHA-256.", e);
    }
  }

  private String format(MessageDigest digest) {
    return "sha256:" + HexFormat.of().formatHex(digest.digest());
  }
}
