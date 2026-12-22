package dev.cloudeko.dist;

import dev.cloudeko.cli.Cloudeko;

public final class Main {

  private Main() {
  }

  public static void main(String[] arguments) {
    System.setProperty("vertx.disableDnsResolver", "true");
    System.exit(new Cloudeko().run(arguments));
  }
}
