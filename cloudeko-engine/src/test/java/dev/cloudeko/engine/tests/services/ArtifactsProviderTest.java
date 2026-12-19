package dev.cloudeko.engine.tests.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.artifacts.api.v1.ListArtifactsRequest;
import dev.cloudeko.artifacts.api.v1.ListReferencesRequest;
import dev.cloudeko.engine.ChangeAction;
import dev.cloudeko.engine.provider.impl.ArtifactsProvider;
import dev.cloudeko.engine.provider.internal.PlannedChange;
import io.vertx.core.json.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ArtifactsProviderTest extends ServiceTest {

  private ArtifactsProvider provider;

  @BeforeEach
  void createProvider() throws IOException {
    provider = new ArtifactsProvider(artifacts, vertx.fileSystem(), project.toString(), "weather");
    Files.createDirectories(project.resolve("frontend/app-1.0/public"));
    Files.writeString(project.resolve("frontend/app-1.0/server.js"), "console.log('hi')");
    Files.writeString(project.resolve("frontend/app-1.0/public/index.html"), "<p>hi</p>");
  }

  @Test
  void plansAPathWithItsDigestAndFolder() throws TimeoutException {
    PlannedChange change = provider.plan("artifacts.frontend", null, new JsonObject().put("path", "frontend"), Set.of(
        "path")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes().getString("digest")).matches("sha256:[0-9a-f]{64}");
    assertThat(Path.of(change.attributes().getString("dir")).resolve("app-1.0/server.js")).hasContent(
        "console.log('hi')");
  }

  @Test
  void keepsTheArtifactUnderItsReferenceOnlyOnceApplied() throws TimeoutException {
    provider.plan("artifacts.frontend", null, new JsonObject().put("path", "frontend"), Set.of("path")).await(TIMEOUT);
    assertThat(artifacts.listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).isEmpty();

    JsonObject attributes = provider.apply("artifacts.frontend", null, new JsonObject().put("path", "frontend"))
        .await(TIMEOUT);

    assertThat(artifacts.listReferences(ListReferencesRequest.getDefaultInstance()).await(TIMEOUT)
        .getReferencesList()).singleElement().satisfies(reference -> {
          assertThat(reference.getName()).isEqualTo("weather/frontend");
          assertThat(reference.getDigest()).isEqualTo(attributes.getString("digest"));
        });
  }

  @Test
  void stripsLeadingFolders() throws TimeoutException {
    JsonObject attributes = provider.apply("artifacts.frontend", null, new JsonObject().put("path", "frontend").put(
        "strip", 1)).await(TIMEOUT);

    assertThat(Path.of(attributes.getString("dir")).resolve("server.js")).hasContent("console.log('hi')");
  }

  @Test
  void failsToStripFoldersThatAreNotShared() throws IOException {
    Files.writeString(project.resolve("frontend/README"), "beside the folder");

    Throwable failure = catchThrowable(() -> provider.apply("artifacts.frontend", null, new JsonObject().put("path",
        "frontend").put("strip", 1)).await(TIMEOUT));

    assertThat(failure).isInstanceOf(IllegalStateException.class).hasMessage("artifacts.frontend has strip: 1, and "
        + "the files of its artifact do not all share 1 leading folders.");
  }

  @Test
  void failsToStripMoreFoldersThanThereAre() {
    assertThat(catchThrowable(() -> provider.apply("artifacts.frontend", null, new JsonObject().put("path",
        "frontend").put("strip", 3)).await(TIMEOUT))).hasMessage("artifacts.frontend has strip: 3, and the files of "
            + "its artifact do not all share 3 leading folders.");
  }

  @Test
  void plansNoChangeWhileTheFilesAreTheSame() throws TimeoutException {
    JsonObject prior = provider.apply("artifacts.frontend", null, new JsonObject().put("path", "frontend")).await(
        TIMEOUT);

    PlannedChange change = provider.plan("artifacts.frontend", prior, new JsonObject().put("path", "frontend"), Set
        .of()).await(TIMEOUT);

    assertThat(change.action()).isNull();
    assertThat(change.attributes()).isEqualTo(prior);
  }

  @Test
  void plansAnUpdateWhenAFileChanged() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("artifacts.frontend", null, new JsonObject().put("path", "frontend")).await(
        TIMEOUT);
    Files.writeString(project.resolve("frontend/app-1.0/server.js"), "console.log('bye')");

    PlannedChange change = provider.plan("artifacts.frontend", prior, new JsonObject().put("path", "frontend"), Set
        .of()).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.UPDATE);
    assertThat(change.attributes().getString("digest")).isNotEqualTo(prior.getString("digest"));
  }

  @Test
  void downloadsASingleFile() throws TimeoutException {
    JsonObject attributes = provider.apply("artifacts.script", null, new JsonObject().put("path",
        "frontend/app-1.0/server.js")).await(TIMEOUT);

    assertThat(Path.of(attributes.getString("dir")).resolve("server.js")).hasContent("console.log('hi')");
  }

  @Test
  void unpacksAnArchiveAndStripsItsFolder() throws TimeoutException, IOException {
    try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(project.resolve("tools.zip")))) {
      zip.putNextEntry(new ZipEntry("tools-1.0/bin/tool"));
      zip.write("echo tool".getBytes());
      zip.closeEntry();
    }

    JsonObject attributes = provider.apply("artifacts.tools", null, new JsonObject().put("path", "tools.zip").put(
        "strip", 1)).await(TIMEOUT);

    assertThat(Path.of(attributes.getString("dir")).resolve("bin/tool")).hasContent("echo tool");
  }

  @Test
  void failsOnAPathThatDoesNotExist() {
    assertThat(catchThrowable(() -> provider.apply("artifacts.frontend", null, new JsonObject().put("path",
        "backend")).await(TIMEOUT))).isInstanceOf(IllegalStateException.class).hasMessageStartingWith(
            "artifacts.frontend cannot be downloaded: ");
  }

  @Test
  void plansACreationWithoutAttributesWhenThePathIsNotKnown() throws TimeoutException {
    PlannedChange change = provider.plan("artifacts.frontend", null, new JsonObject(), Set.of("path")).await(TIMEOUT);

    assertThat(change.action()).isEqualTo(ChangeAction.CREATE);
    assertThat(change.attributes().isEmpty()).isTrue();
  }

  @Test
  void readsTheArtifactWhileItsReferenceHasItsDigest() throws TimeoutException, IOException {
    JsonObject prior = provider.apply("artifacts.frontend", null, new JsonObject().put("path", "frontend")).await(
        TIMEOUT);

    assertThat(provider.read("artifacts.frontend", prior).await(TIMEOUT)).isEqualTo(prior);
    assertThat(provider.read("artifacts.frontend-old", prior).await(TIMEOUT)).isNull();
    assertThat(provider.read("artifacts.frontend", prior.copy().put("digest", "sha256:" + "0".repeat(64))).await(
        TIMEOUT)).isNull();
  }

  @Test
  void deletesTheReferenceAndPrunesTheArtifact() throws TimeoutException {
    JsonObject prior = provider.apply("artifacts.frontend", null, new JsonObject().put("path", "frontend")).await(
        TIMEOUT);

    provider.delete("artifacts.frontend", prior).await(TIMEOUT);
    provider.delete("artifacts.frontend", prior).await(TIMEOUT);

    assertThat(provider.read("artifacts.frontend", prior).await(TIMEOUT)).isNull();
    assertThat(artifacts.listArtifacts(ListArtifactsRequest.getDefaultInstance()).await(TIMEOUT).getArtifactsList())
        .isEmpty();
  }
}
