package dev.cloudeko.common;

import dev.cloudeko.common.impl.SocketPathLimitImpl;

/**
 * The longest path of a Unix domain socket that Java opens and connects to: {@value #BYTES} bytes in UTF-8, on Linux
 * and on Windows. Both have a 108-byte {@code sun_path}, and Java keeps 2 bytes for the null bytes at the start and
 * the end of a name.
 */
public interface SocketPathLimit {

  int BYTES = 106;

  static SocketPathLimit create() {
    return new SocketPathLimitImpl();
  }

  /**
   * Checks the path of a socket before it is opened or connected to.
   *
   * @param path the path, as it is opened or connected to
   * @return the path
   * @throws IllegalArgumentException when the path is longer than the limit, naming the path, its length in bytes, and
   * the limit
   */
  String check(String path);
}
