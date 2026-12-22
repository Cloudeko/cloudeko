package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.Project;
import dev.cloudeko.model.ProjectException;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class ArtifactLockTest {

  private static final String JDK = "https://example.com/jdk.tar.gz";
  private static final String NODE = "https://example.com/node.tar.xz";
  private static final String JDK_DIGEST = "sha256:" + "0123456789abcdef".repeat(4);
  private static final String NODE_DIGEST = "sha256:" + "f".repeat(64);
  private static final String NOT_A_LOCK = "cloudeko.lock is not a JSON object of each URL and its sha256: ";

  private String lockFile(ProjectFiles files) {
    return files.getFolder().resolve("cloudeko.lock").toString();
  }

  private void writeLock(ProjectFiles files, String content) throws IOException {
    Files.writeString(files.getFolder().resolve("cloudeko.lock"), content);
  }

  @Test
  void readsTheDigestOfEachUrl(ProjectFiles files) throws IOException, TimeoutException {
    writeLock(files, """
        {
          "%s": "%s",
          "%s": "%s"
        }
        """.formatted(NODE, NODE_DIGEST, JDK, JDK_DIGEST));

    Project project = files.read(files.getHeader());

    assertThat(project.getArtifactLock().getDigests()).containsExactly(Map.entry(JDK, JDK_DIGEST), Map.entry(NODE,
        NODE_DIGEST));
    assertThat(project.getArtifactLock().get(JDK)).isEqualTo(JDK_DIGEST);
    assertThat(project.getFiles()).containsExactly("cloudeko.yaml", "dev.vars.yaml", "production.vars.yaml",
        "cloudeko.lock");
  }

  @Test
  void readsAnEmptyLock(ProjectFiles files) throws IOException, TimeoutException {
    writeLock(files, "{}\n");

    Project project = files.read(files.getHeader());

    assertThat(project.getArtifactLock().getDigests()).isEmpty();
    assertThat(project.getFiles()).contains("cloudeko.lock");
  }

  @Test
  void leavesTheLockEmptyWithoutItsFile(ProjectFiles files) throws IOException, TimeoutException {
    Project project = files.read(files.getHeader());

    assertThat(project.getArtifactLock().getDigests()).isEmpty();
    assertThat(project.getFiles()).doesNotContain("cloudeko.lock");
  }

  @ParameterizedTest
  @ValueSource(strings = { "", "not json", "[]", "\"sha256\"", "{\"url\": " })
  void failsOnALockThatIsNotAJsonObject(String content, ProjectFiles files) throws IOException {
    writeLock(files, content);

    ProjectException failure = files.readFailure(files.getHeader());

    assertThat(failure.getLocation()).isEqualTo(new Location(lockFile(files), 1, 1));
    assertThat(failure).hasMessageStartingWith(lockFile(files) + ":1:1: " + NOT_A_LOCK);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "sha256:abc",
      "sha512:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      "sha256:0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF",
      "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcde",
      "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef0",
      "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdeg",
      "" })
  void failsOnADigestThatIsNotASha256(String digest, ProjectFiles files) throws IOException {
    writeLock(files, "{\"%s\": \"%s\"}".formatted(JDK, digest));

    assertThat(files.readFailure(files.getHeader())).hasMessage(lockFile(files) + ":1:1: " + NOT_A_LOCK
        + "The digest of " + JDK + " in cloudeko.lock is not sha256: followed by 64 lowercase hexadecimal digits.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "5", "null", "true", "[\"sha256:abc\"]", "{\"sha256\": \"abc\"}" })
  void failsOnADigestThatIsNotText(String digest, ProjectFiles files) throws IOException {
    writeLock(files, "{\"%s\": %s}".formatted(JDK, digest));

    assertThat(files.readFailure(files.getHeader())).hasMessage(lockFile(files) + ":1:1: " + NOT_A_LOCK
        + "The digest of " + JDK + " in cloudeko.lock is not sha256: followed by 64 lowercase hexadecimal digits.");
  }

  @Test
  void failsOnAnErrorInTheProjectBeforeItReadsTheLock(ProjectFiles files) throws IOException {
    writeLock(files, "not json");

    assertThat(files.readFailure(files.getHeader() + "services: {}\n")).hasMessage(files.at(12, 11)
        + "cloudeko.yaml has an unknown key services.");
  }
}
