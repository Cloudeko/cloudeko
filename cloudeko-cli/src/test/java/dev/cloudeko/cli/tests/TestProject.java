package dev.cloudeko.cli.tests;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Path;

public final class TestProject {

  public static final String TOKEN = "s3cret-t0ken";

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private final ProjectFolder folder;

  public TestProject(ProjectFolder folder, String name) {
    this.folder = folder;
    folder.copy(name).file("dev.vars.yaml", createValues());
  }

  public String createValues() {
    try (ServerSocket socket = new ServerSocket(0)) {
      return "java: " + JAVA + "\nport: \"" + socket.getLocalPort() + "\"\n";
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  public TestProject addEnvironment(String name, String mode) {
    folder.file(name + ".vars.yaml", createValues()).edit("cloudeko.yaml",
        "  dev: {mode: live, values: dev.vars.yaml}\n", "  dev: {mode: live, values: dev.vars.yaml}\n  " + name
            + ": {mode: " + mode + ", values: " + name + ".vars.yaml}\n");
    return this;
  }

  public TestProject addArtifact(String name, String url) {
    folder.edit("cloudeko.yaml", "  app: {path: app}\n", "  app: {path: app}\n  " + name + ": {url: \"" + url
        + "\"}\n");
    return this;
  }

  public void setToken(Console console, ServiceDeployment services, String environment) {
    console.input(TOKEN);
    console.succeed(folder, services, "secret", "set", "token", "--env", environment);
  }

  public void apply(Console console, ServiceDeployment services) {
    setToken(console, services, "dev");
    console.succeed(folder, services, "apply", "--env", "dev");
  }
}
