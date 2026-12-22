package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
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
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class UrlArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);
  private static final ResourceAddress TOOL = new ResourceAddress("artifacts.tool");

  private Vertx vertx;
  private ProjectFolder project;
  private ServiceDeployment services;
  private ToolServer server;
  private String url;
  private String sha256;

  @BeforeEach
  void serve(Vertx vertx, ProjectFolder project, ServiceDeployment services) throws IOException, TimeoutException,
      NoSuchAlgorithmException {
    this.vertx = vertx;
    this.project = project;
    this.services = services;
    server = new ToolServer(vertx).listen();
    url = server.serve("/tool.zip", server.zip("echo one\n"));
    sha256 = server.sha256(server.zip("echo one\n"));
  }

  private ArtifactsProvider createProvider(ArtifactLock lock) {
    return new ArtifactsProviderFactory().create(vertx,
        new ProviderOptions().setApplication("hello").setEnvironment("dev").setProjectFolder(
            project.getFolder().toString()).setArtifactsSocket(services.getArtifactsSocket()).setArtifactLock(lock));
  }

  private PlanResponse<ArtifactStatus> plan(ArtifactsProvider provider, ArtifactSpecification keys,
      ArtifactStatus prior, Set<String> changedKeys) throws TimeoutException {
    return provider.plan(new PlanRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL).setPrior(prior)
        .setSpecification(keys).setChangedKeys(changedKeys)).await(TIMEOUT);
  }

  private ArtifactStatus apply(ArtifactsProvider provider, ArtifactSpecification keys) throws TimeoutException {
    return provider.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL).setSpecification(
        keys)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  @Test
  void downloadsALockedUrlWithItsSha256AsTheChecksum() throws TimeoutException {
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, sha256));

    ArtifactStatus status = apply(provider, new ArtifactSpecification().setUrl(url));

    assertThat(status.getDigest()).isEqualTo(sha256);
    assertThat(Path.of(status.getDir()).resolve("tool-1.0/bin/tool")).hasContent("echo one");
    assertThat(server.countRequests()).isEqualTo(1);
    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).singleElement().satisfies(reference -> {
          assertThat(reference.getName()).isEqualTo("hello/dev/tool");
          assertThat(reference.getDigest()).isEqualTo(sha256);
        });
  }

  @Test
  void failsToApplyAUrlMissingFromTheLock() {
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url + "?other", sha256));

    assertThat(catchThrowable(() -> apply(provider, new ArtifactSpecification().setUrl(url)))).isInstanceOf(
        IllegalStateException.class).hasMessage(
            "cloudeko.lock has no sha256 of " + url
                + ", which artifacts.tool downloads. Run cloudeko lock.");
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void failsToPlanAUrlMissingFromTheLock() {
    ArtifactsProvider provider = createProvider(new ArtifactLock());

    assertThat(catchThrowable(() -> plan(provider, new ArtifactSpecification().setUrl(url), null, Set.of("url"))))
        .isInstanceOf(IllegalStateException.class).hasMessage("cloudeko.lock has no sha256 of " + url
            + ", which artifacts.tool downloads. Run cloudeko lock.");
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void failsWhenTheFileDoesNotMatchItsSha256() throws IOException, NoSuchAlgorithmException, TimeoutException {
    String other = server.sha256(server.zip("echo two\n"));
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, other));

    Throwable failure = catchThrowable(() -> apply(provider, new ArtifactSpecification().setUrl(url)));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(
        "artifacts.tool cannot be downloaded: ").hasMessageContaining(sha256).hasMessageContaining(other);
    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();
  }

  @Test
  void plansANewLockedUrlWithoutDownloadingIt() throws TimeoutException {
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, sha256));

    PlanResponse<ArtifactStatus> change = plan(provider, new ArtifactSpecification().setUrl(url), null, Set.of("url"));

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.getStatus().toJson()).isEmpty();
    assertThat(server.countRequests()).isZero();
  }

  @Test
  void plansNoChangeWhileTheKeysAndTheSha256AreTheSame() throws TimeoutException {
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, sha256));
    ArtifactStatus prior = apply(provider, new ArtifactSpecification().setUrl(url));

    PlanResponse<ArtifactStatus> change = plan(provider, new ArtifactSpecification().setUrl(url), prior, Set.of());

    assertThat(change.getAction()).isNull();
    assertThat(change.getStatus().toJson()).isEqualTo(prior.toJson());
    assertThat(server.countRequests()).isEqualTo(1);
  }

  @Test
  void plansAnUpdateWhenTheLockHasAnotherSha256() throws TimeoutException, IOException, NoSuchAlgorithmException {
    ArtifactStatus prior = apply(createProvider(new ArtifactLock().put(url, sha256)), new ArtifactSpecification()
        .setUrl(url));
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, server.sha256(server.zip("echo two\n"))));

    PlanResponse<ArtifactStatus> change = plan(provider, new ArtifactSpecification().setUrl(url), prior, Set.of());

    assertThat(change.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.getStatus().toJson()).isEmpty();
  }

  @Test
  void plansAnUpdateWithoutAttributesWhenItsKeysChange() throws TimeoutException {
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, sha256));
    ArtifactStatus prior = apply(provider, new ArtifactSpecification().setUrl(url));

    PlanResponse<ArtifactStatus> change = plan(provider, new ArtifactSpecification().setUrl(url).setStrip(1), prior,
        Set.of("strip"));

    assertThat(change.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.getStatus().toJson()).isEmpty();
  }

  @Test
  void hasNoFingerprint() throws TimeoutException {
    ArtifactsProvider provider = createProvider(new ArtifactLock().put(url, sha256));

    assertThat(provider.fingerprint(new ArtifactSpecification().setUrl(url)).await(TIMEOUT)).isNull();
    assertThat(server.countRequests()).isZero();
  }
}
