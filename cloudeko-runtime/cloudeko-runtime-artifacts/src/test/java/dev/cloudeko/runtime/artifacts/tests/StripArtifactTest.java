package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.common.testing.ProjectFolder;
import dev.cloudeko.common.testing.ServiceDeployment;
import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.runtime.ApplyRequest;
import dev.cloudeko.runtime.ApplyResponse;
import dev.cloudeko.runtime.ProviderOptions;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.ArtifactStatus;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProvider;
import dev.cloudeko.runtime.artifacts.impl.ArtifactsProviderFactory;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(VertxExtension.class)
class StripArtifactTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(60);
  private static final ResourceAddress TOOL = new ResourceAddress("artifacts.tool");

  private ToolServer server;
  private Buffer served;
  private String url;
  private ArtifactsProvider provider;

  @BeforeEach
  void serve(Vertx vertx, ProjectFolder project, ServiceDeployment services) throws IOException, TimeoutException,
      NoSuchAlgorithmException {
    server = new ToolServer(vertx).listen();
    served = server.zip("echo one\n");
    url = server.serve("/tool.zip", served);
    provider = new ArtifactsProviderFactory().create(vertx, new ProviderOptions().setApplication("hello").setEnvironment("dev")
        .setProjectFolder(project.getFolder().toString()).setArtifactsSocket(services.getArtifactsSocket())
        .setArtifactLock(new ArtifactLock().put(url, server.sha256(served))));
    project.file("frontend/app-1.0/server.js", "console.log('hi')").file("frontend/app-1.0/public/index.html",
        "<p>hi</p>");
  }

  private ArtifactStatus apply(ArtifactSpecification keys) throws TimeoutException {
    return provider.apply(new ApplyRequest<ArtifactSpecification, ArtifactStatus>().setAddress(TOOL).setSpecification(
        keys)).map(ApplyResponse::getStatus).await(TIMEOUT);
  }

  @Test
  void stripsTheLeadingFolderOfADownloadedArchive() throws TimeoutException, NoSuchAlgorithmException {
    ArtifactStatus status = apply(new ArtifactSpecification().setUrl(url).setStrip(1));

    assertThat(Path.of(status.getDir()).resolve("bin/tool")).hasContent("echo one");
    assertThat(status.getDigest()).isEqualTo(server.sha256(served));
  }

  @Test
  void stripsTheLeadingFolderOfAFolder() throws TimeoutException {
    ArtifactStatus status = apply(new ArtifactSpecification().setPath("frontend").setStrip(1));

    assertThat(Path.of(status.getDir()).resolve("server.js")).hasContent("console.log('hi')");
    assertThat(Path.of(status.getDir()).resolve("public/index.html")).hasContent("<p>hi</p>");
  }

  @Test
  void stripsTheLeadingFolderOfAnArchiveOfTheProject(ProjectFolder project) throws TimeoutException, IOException {
    Files.write(project.getFolder().resolve("tool.zip"), served.getBytes());

    ArtifactStatus status = apply(new ArtifactSpecification().setPath("tool.zip").setStrip(1));

    assertThat(Path.of(status.getDir()).resolve("bin/tool")).hasContent("echo one");
  }

  @Test
  void stripsSeveralFolders() throws TimeoutException {
    ArtifactStatus status = apply(new ArtifactSpecification().setUrl(url).setStrip(2));

    assertThat(Path.of(status.getDir()).resolve("tool")).hasContent("echo one");
  }

  @Test
  void keepsEveryFolderWithAStripOf0() throws TimeoutException {
    ArtifactStatus status = apply(new ArtifactSpecification().setUrl(url).setStrip(0));

    assertThat(Path.of(status.getDir()).resolve("tool-1.0/bin/tool")).hasContent("echo one");
  }

  @Test
  void failsWhenTheFilesDoNotAllShareTheFolders(ProjectFolder project) {
    project.file("frontend/README", "beside the folder");

    assertThat(catchThrowable(() -> apply(new ArtifactSpecification().setPath("frontend").setStrip(1)))).isInstanceOf(
        IllegalStateException.class).hasMessage(
            "artifacts.tool has strip: 1, and the files of its artifact do not "
                + "all share 1 leading folders.");
  }

  @Test
  void failsToStripMoreFoldersThanThereAre() {
    assertThat(catchThrowable(() -> apply(new ArtifactSpecification().setUrl(url).setStrip(3)))).isInstanceOf(
        IllegalStateException.class).hasMessage(
            "artifacts.tool has strip: 3, and the files of its artifact do not "
                + "all share 3 leading folders.");
  }

  @Test
  void failsToStripTheFolderOfASingleFile() {
    assertThat(catchThrowable(() -> apply(new ArtifactSpecification().setPath("frontend/app-1.0/server.js").setStrip(
        1)))).isInstanceOf(IllegalStateException.class).hasMessage("artifacts.tool has strip: 1, and the files of its "
            + "artifact do not all share 1 leading folders.");
  }
}
