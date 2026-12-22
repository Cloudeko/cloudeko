package dev.cloudeko.common.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.SocketPathLimit;
import java.io.IOException;
import java.net.SocketException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SocketPathLimitTest {

  private final SocketPathLimit limit = SocketPathLimit.create();

  @TempDir
  private Path folder;

  private String pathOfLength(int bytes) {
    String prefix = folder + "/";
    return prefix + "s".repeat(bytes - prefix.length());
  }

  @Test
  void acceptsAPathOfTheLimitLength() {
    String path = pathOfLength(SocketPathLimit.BYTES);

    assertThat(limit.check(path)).isEqualTo(path);
  }

  @Test
  void failsOnAPathOneByteLongerThanTheLimit() {
    String path = pathOfLength(SocketPathLimit.BYTES + 1);

    Throwable failure = catchThrowable(() -> limit.check(path));

    assertThat(failure).isInstanceOf(IllegalArgumentException.class).hasMessage("The socket path " + path
        + " is 107 bytes long, and a Unix domain socket path can be at most 106 bytes.");
  }

  @Test
  void countsTheBytesOfThePathInUtf8() {
    String path = pathOfLength(SocketPathLimit.BYTES - 1) + "\u00e9";

    Throwable failure = catchThrowable(() -> limit.check(path));

    assertThat(failure).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(" is 107 bytes long");
  }

  @Test
  void opensASocketAtAPathOfTheLimitLength() throws IOException {
    Path path = Path.of(pathOfLength(SocketPathLimit.BYTES));

    try (ServerSocketChannel channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
      channel.bind(UnixDomainSocketAddress.of(path));
    }

    assertThat(path).exists();
    Files.delete(path);
  }

  @Test
  void cannotOpenASocketAtAPathLongerThanTheLimit() throws IOException {
    Path path = Path.of(pathOfLength(SocketPathLimit.BYTES + 1));

    try (ServerSocketChannel channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
      Throwable failure = catchThrowable(() -> channel.bind(UnixDomainSocketAddress.of(path)));

      assertThat(failure).isInstanceOf(SocketException.class).hasMessage("Unix domain path too long");
    }
  }
}
