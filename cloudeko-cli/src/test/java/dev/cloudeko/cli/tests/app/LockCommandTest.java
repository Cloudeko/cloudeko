package dev.cloudeko.cli.tests.app;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.cli.tests.Console;
import dev.cloudeko.cli.tests.ConsoleExtension;
import dev.cloudeko.cli.tests.TestProject;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith({ VertxExtension.class, ConsoleExtension.class })
class LockCommandTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private final AtomicInteger requests = new AtomicInteger();
  private TestProject web;
  private String server;

  @BeforeEach
  void startServer(Vertx vertx, ProjectFolder project) throws TimeoutException {
    web = new TestProject(project, "web");
    int port = vertx.createHttpServer().requestHandler(request -> {
      requests.incrementAndGet();
      request.response().end(Buffer.buffer("the file " + request.path()));
    }).listen(0, "127.0.0.1").await(TIMEOUT).actualPort();
    server = "http://127.0.0.1:" + port;
  }

  private String sha256(String content) throws NoSuchAlgorithmException {
    return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(
        StandardCharsets.UTF_8)));
  }

  @Test
  void writesTheSha256OfEachUrlAndPrintsEach(Console console, ProjectFolder project, ServiceDeployment services)
      throws NoSuchAlgorithmException {
    web.addArtifact("tool", server + "/tool.txt");

    int exitCode = console.cloudeko(project, services, "lock");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo(server + "/tool.txt: " + sha256("the file /tool.txt") + "\n"
        + "Locked 1 URLs in cloudeko.lock.\n");
    assertThat(new JsonObject(project.read("cloudeko.lock"))).isEqualTo(new JsonObject().put(server + "/tool.txt",
        sha256("the file /tool.txt")));
    assertThat(console.error()).isEmpty();
  }

  @Test
  void writesTheUrlsInTheirOrder(Console console, ProjectFolder project, ServiceDeployment services) {
    web.addArtifact("second", server + "/b.txt").addArtifact("first", server + "/a.txt");

    console.cloudeko(project, services, "lock");

    assertThat(new JsonObject(project.read("cloudeko.lock")).fieldNames()).containsExactly(server + "/a.txt", server
        + "/b.txt");
    assertThat(console.output().indexOf("/a.txt")).isLessThan(console.output().indexOf("/b.txt"));
  }

  @Test
  void locksTheUrlsOfEveryEnvironment(Console console, ProjectFolder project, ServiceDeployment services) {
    web.addEnvironment("production", "immutable").addArtifact("tool", server + "/${var.tool}.txt");
    project.edit("cloudeko.yaml", "  port: {type: string}\n", "  port: {type: string}\n  tool: {type: string}\n");
    project.append("dev.vars.yaml", "tool: development\n");
    project.append("production.vars.yaml", "tool: release\n");

    int exitCode = console.cloudeko(project, services, "lock");

    assertThat(exitCode).isZero();
    assertThat(new JsonObject(project.read("cloudeko.lock")).fieldNames()).containsExactly(server + "/development.txt",
        server + "/release.txt");
  }

  @Test
  void locksTheUrlsOfEveryTarget(Console console, ProjectFolder project, ServiceDeployment services) {
    project.edit("cloudeko.yaml", "  app: {path: app}\n", "  app: {path: app}\n  tool:\n    url:\n      select:\n"
        + "        - when: {os: windows}\n          value: " + server + "/windows.txt\n        - default: " + server
        + "/other.txt\n");

    console.cloudeko(project, services, "lock");

    assertThat(new JsonObject(project.read("cloudeko.lock")).fieldNames()).containsExactly(server + "/other.txt",
        server + "/windows.txt");
  }

  @Test
  void downloadsAUrlThatEveryTargetSharesOnce(Console console, ProjectFolder project, ServiceDeployment services) {
    web.addArtifact("tool", server + "/tool.txt");

    console.cloudeko(project, services, "lock");

    assertThat(requests).hasValue(1);
  }

  @Test
  void writesAnEmptyLockForAProjectOfPathsOnly(Console console, ProjectFolder project, ServiceDeployment services) {
    int exitCode = console.cloudeko(project, services, "lock");

    assertThat(exitCode).isZero();
    assertThat(console.output()).isEqualTo("Locked 0 URLs in cloudeko.lock.\n");
    assertThat(new JsonObject(project.read("cloudeko.lock"))).isEmpty();
  }

  @Test
  void dropsAUrlTheProjectNoLongerHas(Console console, ProjectFolder project, ServiceDeployment services) {
    web.addArtifact("tool", server + "/tool.txt");
    console.succeed(project, services, "lock");
    project.edit("cloudeko.yaml", "  tool: {url: \"" + server + "/tool.txt\"}\n", "");

    console.cloudeko(project, services, "lock");

    assertThat(new JsonObject(project.read("cloudeko.lock"))).isEmpty();
  }

  @Test
  void failsOnAUrlThatCannotBeDownloadedAndWritesNoLock(Console console, ProjectFolder project,
      ServiceDeployment services) {
    web.addArtifact("tool", "http://127.0.0.1:1/tool.txt");

    int exitCode = console.cloudeko(project, services, "lock");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).startsWith("artifacts.tool cannot be downloaded: ");
    assertThat(project.getFolder().resolve("cloudeko.lock")).doesNotExist();
  }

  @Test
  void failsInABundle(Console console, ProjectFolder project, ServiceDeployment services) {
    project.file("bundle.json", new JsonObject().put("application", "hello").encode());

    int exitCode = console.cloudeko(project, services, "lock");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.error()).isEqualTo("A lock runs in a project folder, and " + project.getFolder()
        + " is a bundle.\n");
    assertThat(project.getFolder().resolve("cloudeko.lock")).doesNotExist();
  }
}
