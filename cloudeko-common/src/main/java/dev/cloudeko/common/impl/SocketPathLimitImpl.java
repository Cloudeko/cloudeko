package dev.cloudeko.common.impl;

import dev.cloudeko.common.SocketPathLimit;
import java.nio.charset.StandardCharsets;

public final class SocketPathLimitImpl implements SocketPathLimit {

  @Override
  public String check(String path) {
    int length = path.getBytes(StandardCharsets.UTF_8).length;
    if (length > BYTES) {
      throw new IllegalArgumentException("The socket path " + path + " is " + length + " bytes long, and a Unix "
          + "domain socket path can be at most " + BYTES + " bytes.");
    }
    return path;
  }
}
