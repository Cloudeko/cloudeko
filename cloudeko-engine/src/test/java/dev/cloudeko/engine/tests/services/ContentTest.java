package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.engine.ApplyResult;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.WorkloadStatus;
import io.vertx.core.http.RequestOptions;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContentTest extends ServiceTest {

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;
      import java.nio.file.Files;
      import java.nio.file.Path;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1",
              Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            byte[] body = (Files.readString(Path.of(System.getenv("JAR"))) + " "
                + Files.readString(Path.of(System.getenv("CONFIG")))).getBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
          });
          server.start();
        }
      }
      """;

  private static final String CONFIG = """
      name: hello
      version: 1.0.0
      labels:
        os: [%1$s]
        arch: [%2$s]
      targets:
        - {os: %1$s, arch: %2$s}
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
        greeting: {type: string, default: hello}
      artifacts:
        app: {path: app}
      builds:
        jar:
          dir: build
          command: [/bin/sh, -c, "tr -d '\\\\n' < VERSION > out.txt"]
          watch: [VERSION, NOTES]
          output: out.txt
      files:
        config:
          name: config.txt
          content: "greeting=${var.greeting}"
      workloads:
        migrate:
          run: once
          command: [/bin/sh, -c, "cat ${builds.jar.output} >> %3$s; echo >> %3$s"]
        web:
          run: always
          wait_for: [workloads.migrate]
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env:
            JAR: ${builds.jar.output}
            CONFIG: ${files.config.path}
          ports: [http]
          ready: {http: /, port: http}
        client:
          run: once
          command: [/bin/sh, -c, "echo $WEB_URL >> %4$s"]
          env:
            WEB_URL: ${workloads.web.url}
      """;

  private Engine engine;

  @BeforeEach
  void writeProject() throws IOException, TimeoutException {
    String os = System.getProperty("os.name").toLowerCase();
    String arch = System.getProperty("os.arch");
    Files.writeString(project.resolve("cloudeko.yaml"), CONFIG.formatted(os.startsWith("windows") ? "windows" : os,
        switch (arch) {
          case "amd64", "x86_64" -> "x64";
          case "aarch64" -> "arm64";
          default -> arch;
        }, folder.resolve("migrations.txt"), folder.resolve("clients.txt")));
    Files.writeString(project.resolve("dev.vars.yaml"), "java: " + JAVA + "\n");
    Files.createDirectories(project.resolve("app"));
    Files.writeString(project.resolve("app/Server.java"), SERVER);
    Files.createDirectories(project.resolve("build"));
    Files.writeString(project.resolve("build/VERSION"), "1.0\n");
    Files.writeString(project.resolve("build/NOTES"), "first\n");
    engine = Engine.create(new EngineOptions().setProjectFolder(project.toString()).setDataFolder(data.toString())
        .setSupervisorSocket(socket("supervisor")).setArtifactsSocket(socket("artifacts")).setKmsSocket(socket(
            "kms")));
    vertx.deployVerticle(engine).await(TIMEOUT);
    dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);
  }

  private Environment dev() {
    return engine.getApplication().environment("dev");
  }

  private WorkloadStatus web() throws TimeoutException {
    return dev().workloads().get("web").status().await(TIMEOUT);
  }

  private String get(String url) throws TimeoutException {
    return vertx.createHttpClient().request(new RequestOptions().setAbsoluteURI(url)).compose(request -> request
        .send()).compose(response -> response.body()).await(TIMEOUT).toString();
  }

  @Test
  void rerunsTheMigrationThenReplacesTheServiceWhenTheJarHasNewContent() throws TimeoutException, IOException {
    WorkloadStatus before = web();
    Files.writeString(project.resolve("build/VERSION"), "2.0\n");

    Plan plan = dev().plan().update().await(TIMEOUT);
    ApplyResult result = plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress, Change::getAction, Change::getReasons).containsExactly(
        tuple("builds.jar", ChangeAction.UPDATE, List.of()), tuple("workloads.migrate", ChangeAction.REPLACE, List.of(
            "command")),
        tuple("workloads.web", ChangeAction.REPLACE, List.of("env")));
    assertThat(plan.getChanges().get(1).getAfter().getString("command")).isEqualTo("(known after apply)");
    assertThat(result.getChanges()).extracting(Change::getAddress).containsExactly("builds.jar", "workloads.migrate",
        "workloads.web");
    assertThat(folder.resolve("migrations.txt")).hasContent("1.0\n2.0");
    assertThat(web().getPid()).isNotEqualTo(before.getPid());
    assertThat(web().getUrl()).isEqualTo(before.getUrl());
    assertThat(get(web().getUrl())).isEqualTo("2.0 greeting=hello");
    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void changesNothingWhenTheRebuiltJarHasTheSameContent() throws TimeoutException, IOException {
    WorkloadStatus before = web();
    Files.writeString(project.resolve("build/NOTES"), "second\n");

    Plan plan = dev().plan().update().await(TIMEOUT);
    ApplyResult result = plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress).containsExactly("builds.jar", "workloads.migrate",
        "workloads.web");
    assertThat(result.getChanges()).extracting(Change::getAddress, Change::getAction).containsExactly(tuple(
        "builds.jar", ChangeAction.UPDATE));
    assertThat(folder.resolve("migrations.txt")).hasContent("1.0");
    assertThat(web().getPid()).isEqualTo(before.getPid());
    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void replacesWhatReadsThePathOfAFileWhoseContentChanged() throws TimeoutException, IOException {
    WorkloadStatus before = web();
    Files.writeString(project.resolve("dev.vars.yaml"), "java: " + JAVA + "\ngreeting: hi\n");

    Plan plan = dev().plan().update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress, Change::getReasons).containsExactly(tuple(
        "files.config", List.of("content")), tuple("workloads.web", List.of("env")));
    assertThat(web().getPid()).isNotEqualTo(before.getPid());
    assertThat(get(web().getUrl())).isEqualTo("1.0 greeting=hi");
  }

  @Test
  void replacesWhatReadsTheFolderOfAnArtifactWhoseFilesChanged() throws TimeoutException, IOException {
    WorkloadStatus before = web();
    Files.writeString(project.resolve("app/Server.java"), SERVER + "\n");

    Plan plan = dev().plan().update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress, Change::getReasons).containsExactly(tuple(
        "artifacts.app", List.of()), tuple("workloads.web", List.of("command")));
    assertThat(web().getPid()).isNotEqualTo(before.getPid());
  }

  @Test
  void leavesWhatReadsAnAttributeWithoutContent() throws TimeoutException, IOException {
    Files.writeString(project.resolve("build/VERSION"), "2.0\n");

    ApplyResult result = dev().plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    assertThat(result.getChanges()).extracting(Change::getAddress).doesNotContain("workloads.client");
    assertThat(folder.resolve("clients.txt")).hasContent(web().getUrl());
  }

  @Test
  void plansNothingWhenNothingChanged() throws TimeoutException {
    assertThat(dev().plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }
}
