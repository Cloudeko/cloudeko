package dev.cloudeko.it.publishing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.model.Project;
import dev.cloudeko.orchestrator.Application;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.Target;
import dev.cloudeko.publishing.BundleContext;
import dev.cloudeko.publishing.BundleManifest;
import dev.cloudeko.publishing.BundlePipeline;
import dev.cloudeko.yaml.ProjectReader;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BundleTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String CONFIG = """
      name: bundled
      version: 1.0.0
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
        production: {mode: immutable, values: production.vars.yaml}
      artifacts:
        tool: {url: "http://127.0.0.1:%1$s/tool.zip", strip: 1}
        app: {path: app}
      builds:
        greeting:
          dir: build
          command: [/bin/sh, -c, "echo built >> %2$s; mkdir -p out; cp GREETING out/greeting.txt"]
          inputs: [GREETING]
          outputs: [out/greeting.txt]
      workloads:
        show:
          run: once
          command: [/bin/sh, -c, "cat ${builds.greeting.dir}/out/greeting.txt ${artifacts.app.dir}/app.txt ${artifacts.tool.dir}/bin/tool > ${self.data}/seen.txt"]
      """;

  private final AtomicInteger requests = new AtomicInteger();
  private ProjectFolder project;
  private HttpServer server;
  private Plan packable;
  private Path bundle;
  private String digest;

  @BeforeEach
  void writeBundle(Vertx vertx, ProjectFolder project, OrchestratorDeployer orchestrators, ServiceDeployment services,
      @TempDir Path distribution, @TempDir Path output) throws IOException, TimeoutException {
    this.project = project;
    Buffer tool = zip();
    server = vertx.createHttpServer();
    int port = server.requestHandler(request -> {
      requests.incrementAndGet();
      request.response().end(tool);
    }).listen(0, "127.0.0.1").await(TIMEOUT).actualPort();
    project.config(CONFIG.formatted(port, project.getFolder().resolve("builds.txt"))).file("dev.vars.yaml", "{}\n")
        .file("production.vars.yaml", "{}\n").file("app/app.txt", "app\n").file("build/GREETING", "hello\n");
    for (String file : List.of("cloudeko", "cloudeko.ps1", "services.yaml", "bin/cloudeko", "bin/cloudeko-supervisor",
        "bin/cloudeko-artifacts", "bin/cloudeko-kms")) {
      Files.createDirectories(distribution.resolve(file).getParent());
      Files.writeString(distribution.resolve(file), "the distribution's " + file + "\n");
    }
    digest = orchestrators.lock(project, services).getDigests().values().iterator().next();
    Project read = ProjectReader.create(vertx).read(project.getFolder().toString()).await(TIMEOUT);
    Environment dev = orchestrators.deploy(orchestrators.options(project, services), read).environment("dev");
    Map<String, String> labels = new HashMap<>(dev.getTarget().getLabels());
    labels.remove("env");
    bundle = output.resolve("bundled-1.0.0-" + labels.get("os") + "-" + labels.get("arch"));
    BundleContext context = BundleContext.create(orchestrators.getVertx(), read, dev, new Target().setLabels(labels),
        distribution.toString(), bundle.toString());
    packable = context.plan().await(TIMEOUT);
    dev.apply(packable).await(TIMEOUT);
    BundlePipeline.create(vertx).run(context).await(TIMEOUT);
  }

  private Buffer zip() throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("tool-1.0/bin/tool"));
      zip.write("echo tool\n".getBytes());
      zip.closeEntry();
    }
    return Buffer.buffer(bytes.toByteArray());
  }

  private Application deployBundle(OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    server.close().await(TIMEOUT);
    return orchestrators.deploy(orchestrators.options(project, services).setProjectFolder(bundle.toString())
        .setDataFolder(bundle.resolve("data").toString()).setBundle(true));
  }

  @Test
  void plansOnlyWhatTheBundleHolds() {
    assertThat(packable.getChanges()).extracting(change -> change.getAddress().toString()).containsExactlyInAnyOrder(
        "artifacts.tool", "artifacts.app", "builds.greeting");
  }

  @Test
  void holdsTheProjectItsBuildOutputsAndEveryDownload() {
    assertThat(bundle.resolve("artifacts/sha256/" + digest.substring("sha256:".length()))).isDirectory();
    assertThat(bundle.resolve("build/out/greeting.txt")).hasContent("hello");
    assertThat(bundle.resolve("build/GREETING")).doesNotExist();
    assertThat(bundle.resolve("app/app.txt")).hasContent("app");
    assertThat(List.of("cloudeko.yaml", "dev.vars.yaml", "production.vars.yaml", "cloudeko.lock", "cloudeko",
        "cloudeko.ps1", "services.yaml", "bin/cloudeko", "bin/cloudeko-kms")).allSatisfy(
            file -> assertThat(bundle
                .resolve(file)).isRegularFile());
    assertThat(bundle.resolve("data")).isEmptyDirectory();
    assertThat(bundle.resolveSibling(bundle.getFileName() + ".tar.gz")).isRegularFile();
  }

  @Test
  void describesEveryEntryInItsManifest() throws IOException {
    BundleManifest manifest = new BundleManifest(new JsonObject(Files.readString(bundle.resolve("bundle.json"))));

    assertThat(manifest.getApplication()).isEqualTo("bundled");
    assertThat(manifest.getVersion()).isEqualTo("1.0.0");
    assertThat(manifest.getTarget()).doesNotContainKey("env").containsKeys("os", "arch");
    assertThat(manifest.getFiles()).containsEntry("artifacts/sha256/" + digest.substring("sha256:".length()) + "/",
        digest).containsKeys("build/out/greeting.txt", "app/", "cloudeko.yaml", "cloudeko.lock", "bin/cloudeko");
  }

  @Test
  void appliesAnImmutableEnvironmentWithoutTheNetworkAndWithoutBuilding(OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    int served = requests.get();
    Environment production = deployBundle(orchestrators, services).environment("production");

    Plan plan = production.plan().update().await(TIMEOUT);
    production.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString()).containsExactlyInAnyOrder(
        "artifacts.tool", "artifacts.app", "builds.greeting", "workloads.show");
    assertThat(bundle.resolve("data/environments/production/workloads/show/seen.txt")).hasContent("hello\napp\necho tool");
    assertThat(project.getFolder().resolve("builds.txt")).hasContent("built");
    assertThat(requests.get()).isEqualTo(served);
    assertThat(production.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void refusesToApplyALiveEnvironmentFromTheBundle(OrchestratorDeployer orchestrators, ServiceDeployment services)
      throws TimeoutException {
    Environment dev = deployBundle(orchestrators, services).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().compose(dev::apply).await(TIMEOUT))).hasMessage(
        "The environment dev is live, and never runs from a bundle.");
  }

  @Test
  void refusesToApplyAnImmutableEnvironmentFromTheProjectFolder(OrchestratorDeployer orchestrators,
      ServiceDeployment services, @TempDir Path data) throws TimeoutException {
    Environment production = orchestrators.deploy(orchestrators.options(project, services).setDataFolder(data
        .toString())).environment("production");

    assertThat(catchThrowable(() -> production.plan().update().compose(production::apply).await(TIMEOUT)))
        .hasMessageContaining("The environment production is immutable").hasMessageContaining("cloudeko build");
  }
}
