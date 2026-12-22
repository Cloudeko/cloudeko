package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.artifacts.api.v1.ListArtifactsRequest;
import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.artifacts.api.v1.Reference;
import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.DeleteRequest;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.ReadRequest;
import dev.cloudeko.runtime.ReadResponse;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.ArtifactStatus;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProvider;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProviderFactory;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class ReferenceArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);
  private static final ResourceAddress FRONTEND = new ResourceAddress("artifacts.frontend");

  private Vertx vertx;
  private ProjectFolder project;
  private ServiceDeployment services;
  private ArtifactsProvider provider;

  @BeforeEach
  void createProvider(Vertx vertx, ProjectFolder project, ServiceDeployment services) {
    this.vertx = vertx;
    this.project = project;
    this.services = services;
    provider = createProvider("weather", "dev");
    project.file("frontend/server.js", "console.log('hi')").file("backend/server.js", "console.log('api')");
  }

  private ArtifactsProvider createProvider(String application, String environment) {
    return new ArtifactsProviderFactory().create(vertx, new ProviderOptions().setApplication(application)
        .setEnvironment(environment).setProjectFolder(project.getFolder().toString())
        .setArtifactsSocket(services.getArtifactsSocket())
        .setArtifactLock(new ArtifactLock()));
  }

  private ArtifactStatus apply(ResourceAddress address, String path) throws TimeoutException {
    return provider.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(address)
        .setSpecification(new ArtifactSpecification().setPath(path))).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  private ArtifactStatus read(ArtifactsProvider reader, ResourceAddress address, ArtifactStatus prior)
      throws TimeoutException {
    return reader.read(new ReadRequest<ArtifactStatus>().setAddress(address).setPrior(prior)).map(
        ReadResponse::getStatus).await(TIMEOUT);
  }

  private void delete(ResourceAddress address, ArtifactStatus prior) throws TimeoutException {
    provider.delete(new DeleteRequest<ArtifactStatus>().setAddress(address).setPrior(prior)).await(TIMEOUT);
  }

  private void destroy(ResourceAddress address, ArtifactStatus prior) throws TimeoutException {
    provider.delete(new DeleteRequest<ArtifactStatus>().setAddress(address).setPrior(prior).setDestroyed(true))
        .await(TIMEOUT);
  }

  @Test
  void readsTheArtifactWhileItsReferenceHasItsDigest() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");

    assertThat(read(provider, FRONTEND, prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void readsNothingWhenItsReferenceHasAnotherDigest() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");

    assertThat(read(provider, FRONTEND, new ArtifactStatus(prior.toJson()).setDigest("sha256:" + "0".repeat(64))))
        .isNull();
  }

  @Test
  void readsNothingWhenOnlyAReferenceThatStartsWithItsNameExists() throws TimeoutException {
    ArtifactStatus prior = apply(new ResourceAddress("artifacts.frontend-old"), "frontend");

    assertThat(read(provider, FRONTEND, prior)).isNull();
  }

  @Test
  void readsNothingOfAnotherApplication() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");

    assertThat(read(createProvider("hello", "dev"), FRONTEND, prior)).isNull();
  }

  @Test
  void readsNothingOfAnotherEnvironment() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");

    assertThat(read(createProvider("weather", "staging"), FRONTEND, prior)).isNull();
  }

  @Test
  void keepsTheReferenceOfAnotherEnvironment() throws TimeoutException {
    ArtifactsProvider staging = createProvider("weather", "staging");
    ArtifactStatus prior = staging.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(FRONTEND)
        .setSpecification(new ArtifactSpecification().setPath("frontend"))).map(ApplyResponse::getStatus).await(
            TIMEOUT);
    delete(FRONTEND, apply(FRONTEND, "frontend"));

    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).extracting(Reference::getName).containsExactly("weather/staging/frontend");
    assertThat(read(staging, FRONTEND, prior).toJson()).isEqualTo(prior.toJson());
  }

  @Test
  void deletesTheReferenceAndPrunesTheArtifact() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");

    delete(FRONTEND, prior);

    assertThat(read(provider, FRONTEND, prior)).isNull();
    assertThat(services.getArtifacts().listArtifacts(ListArtifactsRequest.getDefaultInstance()).await(TIMEOUT)
        .getArtifactsList()).isEmpty();
  }

  @Test
  void deletesAnArtifactThatIsAlreadyDeleted() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");
    delete(FRONTEND, prior);

    delete(FRONTEND, prior);

    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();
  }

  @Test
  void keepsTheArtifactsOfOtherReferences() throws TimeoutException {
    ArtifactStatus frontend = apply(FRONTEND, "frontend");
    ArtifactStatus backend = apply(new ResourceAddress("artifacts.backend"), "backend");

    delete(FRONTEND, frontend);

    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).extracting(Reference::getName).containsExactly("weather/dev/backend");
    assertThat(read(provider, new ResourceAddress("artifacts.backend"), backend).toJson()).isEqualTo(backend
        .toJson());
    assertThat(services.getArtifacts().listArtifacts(ListArtifactsRequest.getDefaultInstance()).await(TIMEOUT)
        .getArtifactsList()).singleElement().satisfies(artifact -> assertThat(artifact.getDigest()).isEqualTo(
            backend
                .getDigest()));
  }

  @Test
  void deletesTheReferenceOfADestroyedArtifactAndKeepsItsDownload() throws TimeoutException {
    ArtifactStatus prior = apply(FRONTEND, "frontend");

    destroy(FRONTEND, prior);

    assertThat(read(provider, FRONTEND, prior)).isNull();
    assertThat(services.getArtifacts().listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();
    assertThat(services.getArtifacts().listArtifacts(ListArtifactsRequest.getDefaultInstance()).await(TIMEOUT)
        .getArtifactsList()).singleElement().satisfies(artifact -> assertThat(artifact.getDigest()).isEqualTo(
            prior
                .getDigest()));
  }

  @Test
  void prunesTheDownloadThatADestroyedArtifactKeptOnTheNextDelete() throws TimeoutException {
    ArtifactStatus frontend = apply(FRONTEND, "frontend");
    ArtifactStatus backend = apply(new ResourceAddress("artifacts.backend"), "backend");
    destroy(FRONTEND, frontend);

    delete(new ResourceAddress("artifacts.backend"), backend);

    assertThat(services.getArtifacts().listArtifacts(ListArtifactsRequest.getDefaultInstance()).await(TIMEOUT)
        .getArtifactsList()).isEmpty();
  }
}
