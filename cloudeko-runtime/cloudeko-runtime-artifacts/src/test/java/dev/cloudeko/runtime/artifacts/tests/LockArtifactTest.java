package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.LockRequest;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProvider;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProviderFactory;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class LockArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);
  private static final ResourceAddress TOOL = new ResourceAddress("artifacts.tool");

  private ToolServer server;
  private String url;
  private String sha256;
  private ArtifactsProvider provider;

  @BeforeEach
  void serve(Vertx vertx, ProjectFolder project, ServiceDeployment services) throws IOException, TimeoutException,
      NoSuchAlgorithmException {
    server = new ToolServer(vertx).listen();
    url = server.serve("/tool.zip", server.zip("echo one\n"));
    sha256 = server.sha256(server.zip("echo one\n"));
    provider = new ArtifactsProviderFactory().create(vertx, new ProviderOptions().setApplication("hello").setEnvironment("dev")
        .setProjectFolder(project.getFolder().toString()).setArtifactsSocket(services.getArtifactsSocket())
        .setArtifactLock(new ArtifactLock().put(url, "sha256:" + "0".repeat(64))));
  }

  private ArtifactLock lock(ArtifactSpecification keys, String... unknownKeys) throws TimeoutException {
    return provider.lock(new LockRequest<ArtifactSpecification>().setAddress(TOOL).setSpecification(keys)
        .setUnknownKeys(Set.of(unknownKeys))).await(TIMEOUT);
  }

  @Test
  void locksAUrlToTheSha256OfItsFileInsteadOfTheOneTheLockHolds() throws TimeoutException {
    ArtifactLock lock = lock(new ArtifactSpecification().setUrl(url));

    assertThat(lock.getDigests()).containsExactly(entry(url, sha256));
    assertThat(server.countRequests()).isEqualTo(1);
  }

  @Test
  void keepsNoReferenceToWhatItDownloads(ServiceDeployment services) throws TimeoutException {
    lock(new ArtifactSpecification().setUrl(url).setStrip(1));

    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();
  }

  @Test
  void locksNothingForAPath() throws TimeoutException {
    assertThat(lock(new ArtifactSpecification().setPath("frontend")).getDigests()).isEmpty();
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void locksNothingForAPathKnownOnlyAfterApply() throws TimeoutException {
    assertThat(lock(new ArtifactSpecification(), "path").getDigests()).isEmpty();
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void failsOnAUrlKnownOnlyAfterApply() {
    assertThat(catchThrowable(() -> lock(new ArtifactSpecification(), "url"))).isInstanceOf(
        IllegalArgumentException.class).hasMessage(
            "artifacts.tool cannot be locked: its url reads a value that is known only after apply.");
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void failsOnAUrlTheServerDoesNotHave() {
    assertThat(catchThrowable(() -> lock(new ArtifactSpecification().setUrl(url.replace("tool.zip", "gone.zip")))))
        .isInstanceOf(IllegalStateException.class).hasMessageStartingWith("artifacts.tool cannot be downloaded: ");
  }
}
