package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.engine.Change;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.Engine;
import dev.cloudeko.engine.EngineOptions;
import dev.cloudeko.engine.Environment;
import dev.cloudeko.engine.Plan;
import dev.cloudeko.engine.provider.impl.ArtifactsProvider;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.json.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UrlArtifactTest extends ServiceTest {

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
      artifacts:
        tool:
          url: %3$s
          strip: 1
      workloads:
        run-tool:
          run: once
          command: [/bin/sh, "${artifacts.tool.dir}/bin/tool", "%4$s"]
      """;

  private final AtomicInteger requests = new AtomicInteger();
  private Buffer served;
  private String url;
  private ArtifactsProvider provider;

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

  @BeforeEach
  void serve() throws IOException, TimeoutException {
    served = zip("echo one >> \"$1\"\n");
    int port = vertx.createHttpServer().requestHandler(request -> {
      requests.incrementAndGet();
      if (request.path().equals("/tool.zip")) {
        request.response().end(served);
      } else {
        request.response().setStatusCode(404).end();
      }
    }).listen(0, "127.0.0.1").await(TIMEOUT).actualPort();
    url = "http://127.0.0.1:" + port + "/tool.zip";
    provider = new ArtifactsProvider(artifacts, vertx.fileSystem(), project.toString(), "hello");
  }

  private Environment deploy() throws IOException, TimeoutException {
    String os = System.getProperty("os.name").toLowerCase();
    String arch = System.getProperty("os.arch");
    Files.writeString(project.resolve("cloudeko.yaml"), CONFIG.formatted(os.startsWith("windows") ? "windows" : os,
        switch (arch) {
          case "amd64", "x86_64" -> "x64";
          case "aarch64" -> "arm64";
          default -> arch;
        }, url, folder.resolve("runs.txt")));
    Files.writeString(project.resolve("dev.vars.yaml"), "{}\n");
    Engine engine = Engine.create(new EngineOptions().setProjectFolder(project.toString()).setDataFolder(data
        .toString()).setSupervisorSocket(socket("supervisor")).setArtifactsSocket(socket("artifacts")).setKmsSocket(
            socket("kms")));
    vertx.deployVerticle(engine).await(TIMEOUT);
    return engine.getApplication().environment("dev");
  }

  @Test
  void plansANewUrlWithoutDownloadingIt() throws TimeoutException {
    PlannedChange change = provider.plan("artifacts.tool", null, new JsonObject().put("url", url), Set.of("url"))
        .await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes().isEmpty()).isTrue();
    assertThat(requests.get()).isZero();
  }

  @Test
  void downloadsAUrlWithoutAChecksumAndKeepsTheDigestOfItsFile() throws TimeoutException, NoSuchAlgorithmException {
    JsonObject attributes = provider.apply("artifacts.tool", null, new JsonObject().put("url", url).put("strip", 1))
        .await(TIMEOUT);

    assertThat(attributes.getString("digest")).isEqualTo(sha256(served));
    assertThat(Path.of(attributes.getString("dir")).resolve("bin/tool")).hasContent("echo one >> \"$1\"");
    assertThat(artifacts.listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).singleElement().satisfies(reference -> assertThat(reference.getDigest()).isEqualTo(
            sha256(served)));
  }

  @Test
  void plansNoChangeOfAUrlWhoseKeysAreTheSameWithoutAskingTheServer() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("artifacts.tool", null, new JsonObject().put("url", url)).await(TIMEOUT);
    served = zip("echo two\n");
    int asked = requests.get();

    PlannedChange change = provider.plan("artifacts.tool", prior, new JsonObject().put("url", url), Set.of()).await(
        TIMEOUT);

    assertThat(change.action()).isNull();
    assertThat(change.attributes()).isEqualTo(prior);
    assertThat(requests.get()).isEqualTo(asked);
  }

  @Test
  void plansAnUpdateWithAnUnknownDigestWhenItsKeysChange() throws TimeoutException {
    JsonObject prior = provider.apply("artifacts.tool", null, new JsonObject().put("url", url)).await(TIMEOUT);

    PlannedChange change = provider.plan("artifacts.tool", prior, new JsonObject().put("url", url).put("strip", 1),
        Set.of("strip")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.attributes().isEmpty()).isTrue();
  }

  @Test
  void failsOnAUrlTheServerDoesNotHave() {
    assertThat(catchThrowable(() -> provider.apply("artifacts.tool", null, new JsonObject().put("url", url.replace(
        "tool.zip", "gone.zip"))).await(TIMEOUT))).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(
            "artifacts.tool cannot be downloaded: ");
  }

  @Test
  void appliesAUrlArtifactAndPlansNothingMore() throws TimeoutException, IOException, NoSuchAlgorithmException {
    Environment dev = deploy();

    Plan plan = dev.plan().update().await(TIMEOUT);
    plan.apply().await(TIMEOUT);

    assertThat(plan.getChanges()).extracting(Change::getAddress).containsExactly("artifacts.tool",
        "workloads.run-tool");
    assertThat(folder.resolve("runs.txt")).hasContent("one");
    assertThat(new JsonObject(Files.readString(data.resolve("state.json"))).getJsonObject("resources").getJsonObject(
        "artifacts.tool").getJsonObject("attributes").getString("digest")).isEqualTo(sha256(served));
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void picksUpANewFileAtTheUrlOnlyWhenTheArtifactIsReplaced() throws TimeoutException, IOException {
    Environment dev = deploy();
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);
    served = zip("echo two >> \"$1\"\n");

    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
    Plan plan = dev.plan().replace("artifacts.tool").update().await(TIMEOUT);
    List<Change> applied = plan.apply().await(TIMEOUT).getChanges();

    assertThat(plan.getChanges()).extracting(Change::getAddress, Change::getAction, Change::getReasons).containsExactly(
        tuple("artifacts.tool", ChangeAction.REPLACE, List.of()), tuple("workloads.run-tool", ChangeAction.REPLACE,
            List.of("command")));
    assertThat(applied).extracting(Change::getAddress).containsExactly("artifacts.tool", "workloads.run-tool");
    assertThat(folder.resolve("runs.txt")).hasContent("one\ntwo");
    assertThat(dev.plan().update().await(TIMEOUT).getChanges()).isEmpty();
  }

  @Test
  void replacesNothingElseWhenTheFileAtTheUrlIsTheSame() throws TimeoutException, IOException {
    Environment dev = deploy();
    dev.plan().update().await(TIMEOUT).apply().await(TIMEOUT);

    List<Change> applied = dev.plan().replace("artifacts.tool").update().await(TIMEOUT).apply().await(TIMEOUT)
        .getChanges();

    assertThat(applied).extracting(Change::getAddress).containsExactly("artifacts.tool");
    assertThat(folder.resolve("runs.txt")).hasContent("one");
  }
}
