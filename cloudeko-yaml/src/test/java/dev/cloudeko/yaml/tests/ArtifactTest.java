package dev.cloudeko.yaml.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.model.Resource;
import dev.cloudeko.model.ResourceAddress;
import dev.cloudeko.model.annotation.Download;
import dev.cloudeko.model.annotation.ProjectPath;
import dev.cloudeko.model.annotation.Strip;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.Text;
import dev.cloudeko.model.value.Value;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@ExtendWith(VertxExtension.class)
class ArtifactTest {

  private Resource read(ProjectFiles files, String artifacts) throws IOException, TimeoutException {
    return files.read(files.getHeader() + artifacts).getResources().get(new ResourceAddress("artifacts.java"));
  }

  private Object valueOf(Value<?> value) {
    return ((Literal<?>) value).getValue();
  }

  @Test
  void readsAnArtifactThatDownloads(ProjectFiles files) throws IOException, TimeoutException {
    Resource java = read(files, """
        artifacts:
          java:
            url: https://example.com/jdk.tar.gz
            strip: 1
        """);

    assertThat(valueOf(java.getAnnotation(Download.class).url())).isEqualTo("https://example.com/jdk.tar.gz");
    assertThat(valueOf(java.getAnnotation(Strip.class).levels())).isEqualTo(1);
    assertThat(java.getAnnotation(ProjectPath.class)).isNull();
  }

  @Test
  void readsAnArtifactFromTheProject(ProjectFiles files) throws IOException, TimeoutException {
    Resource java = read(files, "artifacts:\n  java: {path: jdk}\n");

    assertThat(valueOf(java.getAnnotation(ProjectPath.class).path())).isEqualTo("jdk");
    assertThat(java.getAnnotation(Download.class)).isNull();
    assertThat(java.getAnnotation(Strip.class)).isNull();
  }

  @Test
  void readsAUrlThatHoldsAVariable(ProjectFiles files) throws IOException, TimeoutException {
    Resource java = read(files, """
        variables:
          version: {type: string}
        artifacts:
          java:
            url: https://example.com/jdk-${var.version}.tar.gz
        """);

    assertThat(java.getAnnotation(Download.class).url()).isInstanceOfSatisfying(Text.class, text -> assertThat(text)
        .hasToString("https://example.com/jdk-${var.version}.tar.gz"));
  }

  @Test
  void failsOnAUrlThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: {url: [a, b]}\n")).hasMessage(files.at(13,
        15) + "artifacts.java.url must be text.");
  }

  @Test
  void failsOnAPathThatIsNoText(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: {path: {dir: jdk}}\n")).hasMessage(files.at(
        13, 16) + "artifacts.java.path must be text.");
  }

  @Test
  void failsOnAnArtifactWithBothPathAndUrl(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: {path: jdk, url: https://example.com/jdk"
        + ".tar.gz}\n")).hasMessage(files.at(13, 26) + "artifacts.java has both path and url, and must have exactly "
            + "one of them.");
  }

  @Test
  void failsAtTheLineOfTheUrlOfAnArtifactWithBothWrittenAsABlock(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            path: jdk
            strip: 1
            url: https://example.com/jdk.tar.gz
        """)).hasMessage(files.at(16, 10) + "artifacts.java has both path and url, and must have exactly one of them.");
  }

  @ParameterizedTest
  @ValueSource(strings = { "{strip: 1}", "{when: {env: dev}}", "{}" })
  void failsOnAnArtifactWithNeitherPathNorUrl(String keys, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java: " + keys + "\n")).hasMessage(files.at(13,
        9) + "artifacts.java has neither path nor url, and must have exactly one of them.");
  }

  @ParameterizedTest
  @ValueSource(ints = { 0, 1, 3 })
  void readsAStripOfZeroOrMore(int strip, ProjectFiles files) throws IOException, TimeoutException {
    Resource java = read(files, "artifacts:\n  java: {url: https://example.com/jdk.tar.gz, strip: " + strip + "}\n");

    assertThat(valueOf(java.getAnnotation(Strip.class).levels())).isEqualTo(strip);
  }

  @ParameterizedTest
  @ValueSource(ints = { -1, -2147483648 })
  void failsOnANegativeStrip(int strip, ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + "artifacts:\n  java:\n    url: https://example.com/jdk.tar.gz\n"
        + "    strip: " + strip + "\n")).hasMessage(files.at(15, 12) + "artifacts.java.strip is " + strip
            + ", and must be 0 or more.");
  }

  @Test
  void failsOnANegativeStripInASelect(ProjectFiles files) {
    assertThat(files.readFailure(files.getHeader() + """
        artifacts:
          java:
            url: https://example.com/jdk.tar.gz
            strip:
              select:
                - when: {os: linux}
                  value: 1
                - default: -1
        """)).hasMessage(files.at(19, 20) + "artifacts.java.strip is -1, and must be 0 or more.");
  }
}
