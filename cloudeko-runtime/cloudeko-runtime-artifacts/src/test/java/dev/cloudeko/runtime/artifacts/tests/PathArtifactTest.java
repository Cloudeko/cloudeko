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
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class PathArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);
  private static final ResourceAddress FRONTEND = new ResourceAddress("artifacts.frontend");

  private ArtifactsProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) {
    provider = new ArtifactsProviderFactory().create(vertx,
        new ProviderOptions().setApplication("weather").setEnvironment("dev")
            .setProjectFolder(project.getFolder().toString()).setArtifactsSocket(services.getArtifactsSocket())
            .setArtifactLock(new ArtifactLock()));
    project.file("frontend/app-1.0/server.js", "console.log('hi')").file("frontend/app-1.0/public/index.html",
        "<p>hi</p>");
  }

  private PlanResponse<ArtifactStatus> plan(ArtifactSpecification keys, ArtifactStatus prior, Set<String> changedKeys)
      throws TimeoutException {
    return provider.plan(new PlanRequest<ArtifactSpecification, ArtifactStatus>().setAddress(FRONTEND).setPrior(prior)
        .setSpecification(keys).setChangedKeys(changedKeys)).await(TIMEOUT);
  }

  private ArtifactStatus apply(ArtifactSpecification keys) throws TimeoutException {
    return provider.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(FRONTEND)
        .setSpecification(keys)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  @Test
  void plansAPathWithTheDigestAndTheFolderOfItsFiles() throws TimeoutException {
    PlanResponse<ArtifactStatus> change = plan(new ArtifactSpecification().setPath("frontend"), null, Set.of("path"));

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.getStatus().getDigest()).matches("sha256:[0-9a-f]{64}");
    assertThat(Path.of(change.getStatus().getDir()).resolve("app-1.0/server.js")).hasContent("console.log('hi')");
  }

  @Test
  void keepsTheArtifactUnderItsReferenceOnlyOnceApplied(ServiceDeployment services) throws TimeoutException {
    plan(new ArtifactSpecification().setPath("frontend"), null, Set.of("path"));
    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();

    ArtifactStatus status = apply(new ArtifactSpecification().setPath("frontend"));

    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).singleElement().satisfies(reference -> {
          assertThat(reference.getName()).isEqualTo("weather/dev/frontend");
          assertThat(reference.getDigest()).isEqualTo(status.getDigest());
        });
  }

  @Test
  void plansNoChangeWhileTheFilesAreTheSame() throws TimeoutException {
    ArtifactStatus prior = apply(new ArtifactSpecification().setPath("frontend"));

    PlanResponse<ArtifactStatus> change = plan(new ArtifactSpecification().setPath("frontend"), prior, Set.of());

    assertThat(change.getAction()).isNull();
    assertThat(change.getStatus().toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void plansAnUpdateWithANewDigestWhenAFileChanges(ProjectFolder project) throws TimeoutException {
    ArtifactStatus prior = apply(new ArtifactSpecification().setPath("frontend"));
    project.file("frontend/app-1.0/server.js", "console.log('bye')");

    PlanResponse<ArtifactStatus> change = plan(new ArtifactSpecification().setPath("frontend"), prior, Set.of());

    assertThat(change.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.getStatus().getDigest()).matches("sha256:[0-9a-f]{64}").isNotEqualTo(prior.getDigest());
  }

  @Test
  void plansAnUpdateWithANewDigestWhenAFileIsAdded(ProjectFolder project) throws TimeoutException {
    ArtifactStatus prior = apply(new ArtifactSpecification().setPath("frontend"));
    project.file("frontend/app-1.0/public/style.css", "p {}");

    PlanResponse<ArtifactStatus> change = plan(new ArtifactSpecification().setPath("frontend"), prior, Set.of());

    assertThat(change.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.getStatus().getDigest()).isNotEqualTo(prior.getDigest());
  }

  @Test
  void plansAnUpdateWhenItsKeysChangeWhileTheFilesAreTheSame() throws TimeoutException {
    ArtifactStatus prior = apply(new ArtifactSpecification().setPath("frontend"));

    PlanResponse<ArtifactStatus> change = plan(new ArtifactSpecification().setPath("frontend"), prior, Set.of(
        "strip"));

    assertThat(change.getAction()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.getStatus().getDigest()).isEqualTo(prior.getDigest());
  }

  @Test
  void downloadsASingleFile() throws TimeoutException {
    ArtifactStatus status = apply(new ArtifactSpecification().setPath("frontend/app-1.0/server.js"));

    assertThat(Path.of(status.getDir()).resolve("server.js")).hasContent("console.log('hi')");
  }

  @Test
  void failsOnAPathThatDoesNotExist() {
    assertThat(catchThrowable(() -> apply(new ArtifactSpecification().setPath("backend")))).isInstanceOf(
        IllegalStateException.class).hasMessageStartingWith("artifacts.frontend cannot be downloaded: ");
  }

  @Test
  void plansACreationWithoutAttributesWhenThePathIsKnownOnlyAfterApply() throws TimeoutException {
    PlanResponse<ArtifactStatus> change = plan(new ArtifactSpecification(), null, Set.of("path"));

    assertThat(change.getAction()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.getStatus().toJson()).isEmpty();
  }

  @Test
  void fingerprintsEveryFileOfAFolder(ProjectFolder project) throws TimeoutException {
    String before = provider.fingerprint(new ArtifactSpecification().setPath("frontend")).await(TIMEOUT);
    String same = provider.fingerprint(new ArtifactSpecification().setPath("frontend")).await(TIMEOUT);

    project.file("frontend/app-1.0/public/style.css", "p {}");

    assertThat(before).matches("sha256:[0-9a-f]{64}").isEqualTo(same);
    assertThat(provider.fingerprint(new ArtifactSpecification().setPath("frontend")).await(TIMEOUT)).isNotEqualTo(
        before);
  }

  @Test
  void fingerprintsASingleFile(ProjectFolder project) throws TimeoutException {
    String before = provider.fingerprint(new ArtifactSpecification().setPath("frontend/app-1.0/server.js")).await(
        TIMEOUT);

    project.file("frontend/app-1.0/server.js", "console.log('bye')");

    assertThat(before).matches("sha256:[0-9a-f]{64}");
    assertThat(provider.fingerprint(new ArtifactSpecification().setPath("frontend/app-1.0/server.js")).await(
        TIMEOUT)).isNotEqualTo(before);
  }

  @Test
  void keepsTheFingerprintOfAFileWhenAnotherFileOfItsFolderChanges(ProjectFolder project) throws TimeoutException {
    String before = provider.fingerprint(new ArtifactSpecification().setPath("frontend/app-1.0/server.js")).await(
        TIMEOUT);

    project.file("frontend/app-1.0/other.js", "other()");

    assertThat(provider.fingerprint(new ArtifactSpecification().setPath("frontend/app-1.0/server.js")).await(
        TIMEOUT)).isEqualTo(before);
  }
}
