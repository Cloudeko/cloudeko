package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.PackRequest;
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
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class PackArtifactTest {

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
        .setArtifactLock(new ArtifactLock().put(url, sha256)));
    project.file("frontend/server.js", "serve()");
  }

  private Map<String, String> pack(ArtifactSpecification keys, ArtifactStatus status) throws TimeoutException {
    return provider.pack(new PackRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL).setSpecification(
        keys).setStatus(status)).await(TIMEOUT);
  }

  @Test
  void packsAUrlUnderTheSha256OfTheLockFromItsFolderInTheCache() throws TimeoutException {
    ArtifactSpecification keys = new ArtifactSpecification().setUrl(url).setStrip(1);
    ArtifactStatus status = provider.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL)
        .setSpecification(keys)).map(ApplyResponse::getStatus).await(TIMEOUT);

    Map<String, String> files = pack(keys, status);

    assertThat(files).containsOnlyKeys("artifacts/sha256/" + sha256.substring("sha256:".length()));
    assertThat(Path.of(files.values().iterator().next())).isAbsolute().isNotEqualTo(Path.of(status.getDir()));
    assertThat(Path.of(files.values().iterator().next()).resolve("tool-1.0/bin/tool")).hasContent("echo one");
    assertThat(server.countRequests()).isEqualTo(1);
  }

  @Test
  void failsToPackAUrlMissingFromTheLock() {
    String other = url.replace("tool.zip", "other.zip");

    assertThat(catchThrowable(() -> pack(new ArtifactSpecification().setUrl(other), new ArtifactStatus().setDigest(
        sha256)))).isInstanceOf(IllegalStateException.class).hasMessage("cloudeko.lock has no sha256 of " + other
            + ", which artifacts.tool downloads. Run cloudeko lock.");
  }

  @Test
  void packsAFolderAtItsPathInTheProject(ProjectFolder project) throws TimeoutException {
    Map<String, String> files = pack(new ArtifactSpecification().setPath("frontend"), new ArtifactStatus());

    assertThat(files).containsExactly(Map.entry("frontend", project.getFolder().resolve("frontend").toString()));
  }

  @Test
  void packsAFileAtItsPathInTheProject(ProjectFolder project) throws TimeoutException {
    Map<String, String> files = pack(new ArtifactSpecification().setPath("./frontend/server.js"),
        new ArtifactStatus());

    assertThat(files).containsExactly(Map.entry("frontend/server.js", project.getFolder().resolve(
        "frontend/server.js").toString()));
  }

  @Test
  void refusesToPackAPathOutsideTheProject() {
    assertThat(catchThrowable(() -> pack(new ArtifactSpecification().setPath("../elsewhere"), new ArtifactStatus())))
        .isInstanceOf(IllegalArgumentException.class).hasMessage("artifacts.tool reads ../elsewhere, outside the "
            + "project folder, so a bundle cannot hold it.");
  }
}
