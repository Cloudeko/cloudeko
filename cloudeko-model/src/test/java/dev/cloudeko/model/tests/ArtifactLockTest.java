package dev.cloudeko.model.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.ArtifactLock;
import dev.cloudeko.model.Project;
import io.vertx.core.json.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ArtifactLockTest {

  private static final String NODE = "sha256:" + "c3d4".repeat(16);
  private static final String JAR = "sha256:" + "9f2c".repeat(16);

  @Test
  void keepsTheDigestOfEachUrl() {
    ArtifactLock lock = new ArtifactLock().put("https://b.example/node.tar.xz", NODE).put("https://a.example/a.jar",
        JAR);

    assertThat(lock.get("https://b.example/node.tar.xz")).isEqualTo(NODE);
    assertThat(lock.get("https://c.example/missing")).isNull();
    assertThat(lock.getDigests().keySet()).containsExactly("https://a.example/a.jar", "https://b.example/node.tar.xz");
  }

  @Test
  void replacesTheDigestOfAUrlItHas() {
    ArtifactLock lock = new ArtifactLock().put("https://a.example/a.jar", JAR).put("https://a.example/a.jar", NODE);

    assertThat(lock.getDigests()).containsExactly(java.util.Map.entry("https://a.example/a.jar", NODE));
  }

  @Test
  void isAFlatJsonObjectOfUrlsAndDigests() {
    JsonObject json = new JsonObject().put("https://b.example/b", NODE).put("https://a.example/a", JAR);

    ArtifactLock lock = new ArtifactLock(json);

    assertThat(lock.toJson()).isEqualTo(json);
    assertThat(lock.toJson().fieldNames()).containsExactly("https://a.example/a", "https://b.example/b");
    assertThat(new ArtifactLock().toJson()).isEqualTo(new JsonObject());
  }

  @ParameterizedTest
  @ValueSource(strings = { "9f2c", "sha256:9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C9F2C",
      "sha256:9f2c", "sha512:9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c9f2c", "" })
  void failsOnADigestThatIsNotSha256(String digest) {
    assertThat(catchThrowable(() -> new ArtifactLock().put("https://a.example/a", digest))).isInstanceOf(
        IllegalArgumentException.class).hasMessage(
            "The digest of https://a.example/a in cloudeko.lock is not sha256: "
                + "followed by 64 lowercase hexadecimal digits.");
  }

  @Test
  void failsToReadAJsonObjectWithADigestThatIsNotSha256() {
    assertThat(catchThrowable(() -> new ArtifactLock(new JsonObject().put("https://a.example/a", 12)))).isInstanceOf(
        IllegalArgumentException.class);
  }

  @Test
  void givesDigestsThatCannotBeChanged() {
    assertThat(catchThrowable(() -> new ArtifactLock().getDigests().put("a", JAR))).isInstanceOf(
        UnsupportedOperationException.class);
  }

  @Test
  void isKeptByTheProject() {
    Project project = new Project();

    project.getArtifactLock().put("https://a.example/a.jar", JAR);

    assertThat(project.getArtifactLock().get("https://a.example/a.jar")).isEqualTo(JAR);
  }
}
