package dev.cloudeko.it.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.it.OrchestratorDeployer;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.orchestrator.Environment;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.plan.Plan;
import dev.cloudeko.plan.ResourceChange;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import io.vertx.junit5.VertxExtension;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UrlArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);

  private static final String CONFIG = """
      name: hello
      version: 1.0.0
      labels: {os: [linux, mac os x, windows], arch: [x64, arm64]}
      targets: [{os: linux, arch: x64}, {os: linux, arch: arm64}, {os: mac os x, arch: x64},
        {os: mac os x, arch: arm64}, {os: windows, arch: x64}, {os: windows, arch: arm64}]
      environments:
        dev: {mode: live, values: dev.vars.yaml}
      artifacts:
        tool:
          url: %1$s
          strip: 1
      workloads:
        run-tool:
          run: once
          command: [/bin/sh, "${artifacts.tool.dir}/bin/tool", "%2$s"]
      """;

  private String url;
  private Buffer served;

  @BeforeEach
  void serveTool(Vertx vertx, ProjectFolder project) throws TimeoutException, IOException {
    served = zip("echo one >> \"$1\"\n");
    url = "http://127.0.0.1:" + vertx.createHttpServer().requestHandler(request -> request.response().end(served))
        .listen(0, "127.0.0.1").await(TIMEOUT).actualPort() + "/tool.zip";
    project.config(CONFIG.formatted(url, project.getFolder().resolve("runs.txt"))).file("dev.vars.yaml", "{}\n");
  }

  private Buffer zip(String script) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("tool-1.0/bin/tool"));
      zip.write(script.getBytes());
      zip.closeEntry();
    }
    return Buffer.buffer(bytes.toByteArray());
  }

  private String sha256(Buffer content) throws NoSuchAlgorithmException {
    return "sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes()));
  }

  private Environment lockAndDeploy(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    orchestrators.lock(project, services);
    return orchestrators.deploy(project, services).environment("dev");
  }

  @Test
  void locksEachUrlOnceWithTheSha256OfItsFile(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException, NoSuchAlgorithmException {
    ArtifactLock lock = orchestrators.lock(project, services);

    assertThat(lock.getDigests()).containsExactly(entry(url, sha256(served)));
    assertThat(new JsonObject(project.read("cloudeko.lock"))).isEqualTo(new JsonObject().put(url, sha256(served)));
  }

  @Test
  void appliesAUrlArtifactAndPlansNothingMore(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException, NoSuchAlgorithmException {
    Environment dev = lockAndDeploy(project, orchestrators, services);

    Plan plan = dev.plan().update().await(TIMEOUT);
    dev.apply(plan).await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString()).containsExactly("artifacts.tool",
        "workloads.run-tool");
    assertThat(project.getFolder().resolve("runs.txt")).hasContent("one");
    assertThat(project.state("dev").getJsonObject("resources").getJsonObject("artifacts.tool").getJsonObject("attributes")
        .getString("digest")).isEqualTo(sha256(served));
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void picksUpANewFileAtTheUrlOnlyAfterALock(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException, IOException, NoSuchAlgorithmException {
    Environment dev = lockAndDeploy(project, orchestrators, services);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    served = zip("echo two >> \"$1\"\n");

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
    dev = lockAndDeploy(project, orchestrators, services);
    Plan plan = dev.plan().update().await(TIMEOUT);
    List<ResourceChange> applied = dev.apply(plan).await(TIMEOUT).getChanges();

    assertThat(project.read("cloudeko.lock")).contains(sha256(served));
    assertThat(plan.getChanges()).extracting(change -> change.getAddress().toString(), ResourceChange::getAction)
        .containsExactly(tuple("artifacts.tool", ChangeAction.UPDATE), tuple("workloads.run-tool",
            ChangeAction.REPLACE));
    assertThat(applied).hasSize(2);
    assertThat(project.getFolder().resolve("runs.txt")).hasContent("one\ntwo");
  }

  @Test
  void failsToReplaceAUrlWhoseFileNoLongerMatchesTheLock(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException, IOException {
    Environment dev = lockAndDeploy(project, orchestrators, services);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);
    served = zip("echo two >> \"$1\"\n");
    Plan plan = dev.plan().replace(new ResourceAddress("artifacts.tool")).update().await(TIMEOUT);

    assertThat(catchThrowable(() -> dev.apply(plan).await(TIMEOUT))).hasMessageStartingWith(
        "artifacts.tool failed: artifacts.tool cannot be downloaded: ");
    assertThat(project.getFolder().resolve("runs.txt")).hasContent("one");
  }

  @Test
  void failsToPlanAUrlThatTheLockDoesNotHold(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException, IOException {
    orchestrators.lock(project, services);
    Files.delete(project.getFolder().resolve("cloudeko.lock"));
    Environment dev = orchestrators.deploy(project, services).environment("dev");

    assertThat(catchThrowable(() -> dev.plan().update().await(TIMEOUT))).hasMessage(
        "cloudeko.lock has no sha256 of " + url + ", which artifacts.tool downloads. Run cloudeko lock.");
  }

  @Test
  void replacesNothingElseWhenTheFileAtTheUrlIsTheSame(ProjectFolder project, OrchestratorDeployer orchestrators,
      ServiceDeployment services) throws TimeoutException {
    Environment dev = lockAndDeploy(project, orchestrators, services);
    dev.plan().update().compose(dev::apply).await(TIMEOUT);

    List<ResourceChange> applied = dev.plan()
        .replace(new ResourceAddress("artifacts.tool"))
        .update()
        .compose(dev::apply)
        .await(TIMEOUT)
        .getChanges();

    assertThat(applied).extracting(change -> change.getAddress().toString()).containsExactly("artifacts.tool");
    assertThat(project.getFolder().resolve("runs.txt")).hasContent("one");
  }
}
