package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildType;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildFingerprintTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException, InterruptedException {
    project = new BuildProject(vertx, folder, false).file(".gitignore", "out/\n")
        .file("app/src/Main.txt", "one")
        .file("app/README.md", "readme")
        .file("app/out/main.txt", "one")
        .file("other/Other.txt", "other")
        .git("init", "-q")
        .git("add", ".");
    specification = project.specification("true");
  }

  private String fingerprint() throws TimeoutException {
    return project.getProvider().fingerprint(specification).await(TIMEOUT);
  }

  @Test
  void isTheFingerprintOfItsInputs() throws TimeoutException {
    assertThat(fingerprint()).matches("sha256:[0-9a-f]{64}").isEqualTo(fingerprint());
  }

  @Test
  void changesWhenAnInputIsWritten() throws TimeoutException, IOException {
    String before = fingerprint();

    project.file("app/src/Main.txt", "one more");

    assertThat(fingerprint()).isNotEqualTo(before);
  }

  @Test
  void changesWhenAnInputIsAdded() throws TimeoutException, IOException {
    String before = fingerprint();

    project.file("app/src/New.txt", "new");

    assertThat(fingerprint()).isNotEqualTo(before);
  }

  @Test
  void changesWhenAnInputIsDeleted() throws TimeoutException, IOException {
    String before = fingerprint();

    Files.delete(project.getFolder().resolve("app/README.md"));

    assertThat(fingerprint()).isNotEqualTo(before);
  }

  @Test
  void staysWhenAFileThatIsNoInputChanges() throws TimeoutException, IOException {
    String before = fingerprint();

    project.file("app/out/main.txt", "two and more").file("other/Other.txt", "changed other");

    assertThat(fingerprint()).isEqualTo(before);
  }

  @Test
  void followsItsListedInputs() throws TimeoutException, IOException {
    specification.setInputs(List.of(BuildType.DEFAULT_INPUTS, "!README.md"));
    String before = fingerprint();

    project.file("app/README.md", "changed readme");

    assertThat(fingerprint()).isEqualTo(before);
  }

  @Test
  void isNullWhileAKeyIsUnknown() throws TimeoutException {
    specification.setInputs(null);

    assertThat(fingerprint()).isNull();
  }
}
