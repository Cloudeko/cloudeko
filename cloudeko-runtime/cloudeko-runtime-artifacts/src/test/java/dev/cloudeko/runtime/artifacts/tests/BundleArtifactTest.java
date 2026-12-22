package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.PackRequest;
import dev.cloudeko.runtime.PlanRequest;
import dev.cloudeko.runtime.PlanResponse;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.ArtifactStatus;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProvider;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProviderFactory;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BundleArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);
  private static final ResourceAddress TOOL = new ResourceAddress("artifacts.tool");
  private static final String SHA256 = "sha256:" + "ab".repeat(32);

  @TempDir
  private Path bundle;
  private Vertx vertx;
  private ServiceDeployment services;
  private ToolServer server;
  private String url;

  @BeforeEach
  void serve(Vertx vertx, ServiceDeployment services) throws IOException, TimeoutException {
    this.vertx = vertx;
    this.services = services;
    server = new ToolServer(vertx).listen();
    url = server.serve("/tool.zip", server.zip("echo one\n"));
    new ProjectFolder(bundle).file("artifacts/sha256/" + "ab".repeat(32) + "/tool-1.0/bin/tool", "echo bundled")
        .file("frontend/server.js", "serve()");
  }

  private ArtifactsProvider createProvider(Path folder, boolean isBundle, ArtifactLock lock) {
    return new ArtifactsProviderFactory().create(vertx,
        new ProviderOptions().setApplication("hello").setEnvironment("dev").setProjectFolder(
            folder.toString()).setArtifactsSocket(services.getArtifactsSocket()).setBundle(isBundle).setArtifactLock(
                lock));
  }

  private ArtifactStatus apply(ArtifactsProvider provider, ArtifactSpecification keys) throws TimeoutException {
    return provider.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL).setSpecification(
        keys)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private void copyFiles(Path source, Path target) throws IOException {
    try (Stream<Path> paths = Files.walk(source)) {
      for (Path file : paths.filter(Files::isRegularFile).toList()) {
        Files.createDirectories(target.resolve(source.relativize(file)).getParent());
        Files.copy(file, target.resolve(source.relativize(file)));
      }
    }
  }

  @Test
  void downloadsAUrlFromTheFolderOfItsSha256WithoutTheServer() throws TimeoutException {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock().put(url, SHA256));

    ArtifactStatus status = apply(provider, new ArtifactSpecification().setUrl(url).setStrip(1));

    assertThat(Path.of(status.getDir()).resolve("bin/tool")).hasContent("echo bundled");
    assertThat(status.getDigest()).matches("sha256:[0-9a-f]{64}");
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void plansAUrlWithTheDigestOfItsFolderInTheBundle() throws TimeoutException {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock().put(url, SHA256));
    ArtifactSpecification keys = new ArtifactSpecification().setUrl(url).setStrip(1);

    PlanResponse<ArtifactStatus> change = provider.plan(new PlanRequest<ArtifactSpecification, ArtifactStatus>()
        .setAddress(TOOL).setSpecification(keys).setChangedKeys(Set.of("url", "strip"))).await(TIMEOUT);

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.getStatus().getDigest()).isEqualTo(apply(provider, keys).getDigest());
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void plansNoChangeWhileTheBundleHoldsTheSameFiles() throws TimeoutException {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock().put(url, SHA256));
    ArtifactStatus prior = apply(provider, new ArtifactSpecification().setUrl(url));

    PlanResponse<ArtifactStatus> change = provider.plan(new PlanRequest<ArtifactSpecification, ArtifactStatus>()
        .setAddress(TOOL).setPrior(prior).setSpecification(new ArtifactSpecification().setUrl(url)).setChangedKeys(Set
            .of()))
        .await(TIMEOUT);

    assertThat(change.getAction()).isNull();
    assertThat(change.getStatus().toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void downloadsAUrlThatTheBundleLacksFromItsServer() throws TimeoutException, NoSuchAlgorithmException, IOException {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock().put(url, server.sha256(server.zip(
        "echo one\n"))));

    ArtifactStatus status = apply(provider, new ArtifactSpecification().setUrl(url).setStrip(1));

    assertThat(Path.of(status.getDir()).resolve("bin/tool")).hasContent("echo one\n");
    assertThat(server.countRequests()).isEqualTo(1);
  }

  @Test
  void plansAUrlThatTheBundleLacksWithoutTheServer() throws TimeoutException, NoSuchAlgorithmException, IOException {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock().put(url, server.sha256(server.zip(
        "echo one\n"))));

    PlanResponse<ArtifactStatus> change = provider.plan(new PlanRequest<ArtifactSpecification, ArtifactStatus>()
        .setAddress(TOOL).setSpecification(new ArtifactSpecification().setUrl(url)).setChangedKeys(Set.of("url")))
        .await(TIMEOUT);

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void failsWhenAUrlThatTheBundleLacksHasAnotherSha256() {
    String other = "sha256:" + "cd".repeat(32);
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock().put(url, other));

    assertThat(catchThrowable(() -> apply(provider, new ArtifactSpecification().setUrl(url)))).isInstanceOf(
        IllegalStateException.class).hasMessageStartingWith(
            "artifacts.tool cannot be downloaded: Download of '" + url
                + "' has digest ")
        .hasMessageEndingWith("not its checksum '" + other + "'.");
  }

  @Test
  void failsOnAUrlMissingFromTheLock() {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock());

    assertThat(catchThrowable(() -> apply(provider, new ArtifactSpecification().setUrl(url)))).isInstanceOf(
        IllegalStateException.class).hasMessage(
            "cloudeko.lock has no sha256 of " + url
                + ", which artifacts.tool downloads. Run cloudeko lock.");
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void downloadsAPathAtItsPathInTheBundle() throws TimeoutException {
    ArtifactsProvider provider = createProvider(bundle, true, new ArtifactLock());

    ArtifactStatus status = apply(provider, new ArtifactSpecification().setPath("frontend"));

    assertThat(Path.of(status.getDir()).resolve("server.js")).hasContent("serve()");
  }

  @Test
  void downloadsWhatAProjectPacksForItsBundle(ProjectFolder project) throws TimeoutException,
      NoSuchAlgorithmException, IOException {
    ArtifactLock lock = new ArtifactLock().put(url, server.sha256(server.zip("echo one\n")));
    ArtifactsProvider packer = createProvider(project.getFolder(), false, lock);
    ArtifactSpecification keys = new ArtifactSpecification().setUrl(url).setStrip(1);
    Map<String, String> files = packer.pack(new PackRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL)
        .setSpecification(keys).setStatus(apply(packer, keys))).await(TIMEOUT);
    for (Map.Entry<String, String> entry : files.entrySet()) {
      copyFiles(Path.of(entry.getValue()), bundle.resolve(entry.getKey()));
    }

    ArtifactStatus status = apply(createProvider(bundle, true, lock), keys);

    assertThat(Path.of(status.getDir()).resolve("bin/tool")).hasContent("echo one");
    assertThat(server.countRequests()).isEqualTo(1);
  }
}
