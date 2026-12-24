package dev.cloudeko.it.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ApplyResult;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ContentTest {

  private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String SERVER = """
      import com.sun.net.httpserver.HttpServer;
      import java.net.InetSocketAddress;
      import java.nio.file.Files;
      import java.nio.file.Path;

      public class Server {
        public static void main(String[] arguments) throws Exception {
          HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(System.getenv("PORT"))), 0);
          server.createContext("/", exchange -> {
            byte[] body = (Files.readString(Path.of(System.getenv("JAR"))) + " greeting=" + System.getenv("GREETING")).getBytes();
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
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      variables:
        java: {type: string}
        port: {type: string}
        greeting: {type: string, default: hello}
      artifacts:
        app: {path: app}
      builds:
        jar:
          dir: build
          command: [/bin/sh, -c, "tr -d '\\\\n' < VERSION > out.txt"]
          inputs: [VERSION, NOTES]
          outputs: [out.txt]
      workloads:
        migrate:
          run: once
          command: [/bin/sh, -c, "cat ${builds.jar.dir}/out.txt >> %1$s; echo >> %1$s"]
        web:
          run: always
          wait_for: [workloads.migrate]
          command: ["${var.java}", "${artifacts.app.dir}/Server.java"]
          env:
            PORT: ${var.port}
            JAR: ${builds.jar.dir}/out.txt
            GREETING: ${var.greeting}
          ready: {http: "http://127.0.0.1:${var.port}/"}
        client:
          run: once
          command: [/bin/sh, -c, "echo $WEB_DATA >> %2$s"]
          env:
            WEB_DATA: ${workloads.web.data}
      """;

  private String url;
  private HttpClient client;
  private String values;

  @BeforeEach
  void createClient(Vertx vertx) {
    client = vertx.createHttpClient();
  }

  @BeforeEach
  void writeProject(ProjectFolder project) throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      url = "http://127.0.0.1:" + socket.getLocalPort();
      values = "java: " + JAVA + "\nport: " + socket.getLocalPort() + "\n";
    }
    project.config(CONFIG.formatted(project.getFolder().resolve("migrations.txt"), project.getFolder().resolve(
        "clients.txt"))).file("dev.vars.yaml", values).file("app/Server.java", SERVER).file("build/VERSION", "1.0\n")
        .file("build/NOTES", "first\n");
  }

  private long applyThenUndeploy(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = orchestrators.deploy(project, services).environment("dev");
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    long pid = pid(dev);
    orchestrators.undeploy();
    return pid;
  }

  private long pid(Environment dev) throws TimeoutException {
    return dev.workload("web").status().await(TIMEOUT).getPid();
  }

  private String get() throws TimeoutException {
    return client.request(new RequestOptions().setAbsoluteURI(url)).compose(request -> request.send().compose(
        HttpClientResponse::body)).await(TIMEOUT).toString();
  }

  @Test
  void rerunsTheMigrationThenReplacesTheServiceWhenTheJarHasNewContent(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    long before = applyThenUndeploy(project, orchestrators, services);
    project.file("build/VERSION", "2.0\n");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    ApplyResult result = dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges())
        .extracting(change -> change.getAddress().toString(), ResourceChange::getAction, ResourceChange::getReasons)
        .containsExactly(tuple("builds.jar", ChangeAction.UPDATE, List.of()), tuple("workloads.migrate",
            ChangeAction.REPLACE, List.of("builds.jar")),
            tuple("workloads.web", ChangeAction.REPLACE, List.of(
                "builds.jar")));
    assertThat(plan.getChanges().get(1).getUnknownKeys()).containsExactly("command");
    assertThat(plan.getChanges().get(1).getBefore().getString("builds.jar")).startsWith("sha256:");
    assertThat(plan.getChanges().get(1).getAfter().getString("builds.jar")).isEqualTo("(known after apply)");
    assertThat(result.getChanges()).extracting(change -> change.getAddress().toString()).containsExactly("builds.jar",
        "workloads.migrate", "workloads.web");
    assertThat(project.getFolder().resolve("migrations.txt")).hasContent("1.0\n2.0");
    assertThat(pid(dev)).isNotEqualTo(before);
    assertThat(get()).isEqualTo("2.0 greeting=hello");
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void changesNothingWhenTheRebuiltJarHasTheSameContent(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    long before = applyThenUndeploy(project, orchestrators, services);
    project.file("build/NOTES", "second\n");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    ApplyResult result = dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString()).containsExactly("builds.jar",
        "workloads.migrate", "workloads.web");
    assertThat(result.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getAction)
        .containsExactly(tuple("builds.jar", ChangeAction.UPDATE));
    assertThat(project.getFolder().resolve("migrations.txt")).hasContent("1.0");
    assertThat(pid(dev)).isEqualTo(before);
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void replacesWhatReadsAVariableWhoseValueChanged(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    long before = applyThenUndeploy(project, orchestrators, services);
    project.file("dev.vars.yaml", values + "greeting: hi\n");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getReasons)
        .containsExactly(tuple("workloads.web", List.of("env")));
    assertThat(pid(dev)).isNotEqualTo(before);
    assertThat(get()).isEqualTo("1.0 greeting=hi");
  }

  @Test
  void replacesWhatReadsTheFolderOfAnArtifactWhoseFilesChanged(ProjectFolder project,
      OrchestratorDeployer orchestrators, ServiceDeployment services) throws TimeoutException {
    long before = applyThenUndeploy(project, orchestrators, services);
    project.file("app/Server.java", SERVER + "\n");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getReasons)
        .containsExactly(tuple("artifacts.app", List.of()), tuple("workloads.web", List.of("artifacts.app")));
    assertThat(pid(dev)).isNotEqualTo(before);
  }

  @Test
  void runsNoOnceAgainThatReadsAnAttributeWithoutContent(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    applyThenUndeploy(project, orchestrators, services);
    project.file("build/VERSION", "2.0\n");
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    ApplyResult result = dev.plan().update().compose(dev::apply).await(TIMEOUT);

    assertThat(result.getChanges()).extracting(change -> change.getAddress().toString()).doesNotContain(
        "workloads.client");
    assertThat(project.getFolder().resolve("clients.txt"))
        .hasContent(project.getDataFolder().resolve("environments/dev/workloads/web")
            .toString());
  }
}
