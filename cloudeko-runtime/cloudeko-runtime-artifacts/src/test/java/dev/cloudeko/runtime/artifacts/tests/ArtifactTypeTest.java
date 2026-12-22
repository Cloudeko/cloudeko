package dev.cloudeko.runtime.artifacts.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.cloudeko.model.Location;
import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.resource.Artifact;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.VariableReference;
import dev.cloudeko.runtime.artifacts.ArtifactSpecification;
import dev.cloudeko.runtime.artifacts.ArtifactStatus;
import dev.cloudeko.runtime.artifacts.ArtifactType;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import io.vertx.core.json.JsonObject;
import org.junit.jupiter.api.Test;

class ArtifactTypeTest {

  private final ArtifactType type = new ArtifactType();

  private Throwable failure(Artifact artifact) {
    return catchThrowable(() -> type.specify(artifact, new FakeKeyReader()));
  }

  @Test
  void ownsTheSectionArtifactsWithNothingSensitive() {
    assertThat(type.getSection()).isEqualTo("artifacts");
    assertThat(type.getResourceClass()).isEqualTo(Artifact.class);
    assertThat(type.getSensitive()).isEmpty();
  }

  @Test
  void specifiesAPath() {
    FakeKeyReader reader = new FakeKeyReader();

    ArtifactSpecification specification = type.specify(new Artifact("site").setPath("site"), reader);

    assertThat(specification.getPath()).isEqualTo("site");
    assertThat(specification.getUrl()).isNull();
    assertThat(specification.getStrip()).isNull();
    assertThat(reader.getKeys()).containsExactly("path");
  }

  @Test
  void specifiesAUrlWithItsStrip() {
    FakeKeyReader reader = new FakeKeyReader();

    ArtifactSpecification specification = type.specify(new Artifact("jdk").setUrl("https://example.com/jdk.tar.gz")
        .setStrip(1), reader);

    assertThat(specification.getUrl()).isEqualTo("https://example.com/jdk.tar.gz");
    assertThat(specification.getStrip()).isEqualTo(1);
    assertThat(reader.getKeys()).containsExactly("url", "strip");
  }

  @Test
  void takesAnHttpUrlAndAStripOf0() {
    ArtifactSpecification specification = type.specify(new Artifact("jdk").setUrl("http://example.com/jdk.zip")
        .setStrip(0), new FakeKeyReader());

    assertThat(specification.getUrl()).isEqualTo("http://example.com/jdk.zip");
    assertThat(specification.getStrip()).isZero();
  }

  @Test
  void failsWithNeitherAPathNorAUrl() {
    assertThat(failure(new Artifact("jdk"))).isInstanceOf(ProjectException.class)
        .hasMessage("artifacts.jdk has neither a path nor a url.");
  }

  @Test
  void failsWithBothAPathAndAUrl() {
    assertThat(failure(new Artifact("jdk").setPath("jdk").setUrl("https://example.com/jdk.zip")))
        .isInstanceOf(ProjectException.class)
        .hasMessage("artifacts.jdk has both a path and a url.");
  }

  @Test
  void failsOnAnEmptyPathAtItsValue() {
    Location location = new Location("cloudeko.yaml", 3, 11);

    assertThat(failure(new Artifact("site").setPath(new Literal<>("", location)))).isInstanceOf(
        ProjectException.class).hasMessage("cloudeko.yaml:3:11: artifacts.site.path is empty.");
  }

  @Test
  void failsOnAUrlOfAnotherSchemeWithoutTheValue() {
    Location location = new Location("cloudeko.yaml", 5, 10);

    assertThat(failure(new Artifact("jdk").setUrl(new Literal<>("ftp://hunter2@example.com/jdk.zip", location))))
        .isInstanceOf(ProjectException.class)
        .hasMessage("cloudeko.yaml:5:10: artifacts.jdk.url must start with http:// or https://.")
        .hasMessageNotContaining("hunter2");
  }

  @Test
  void failsOnANegativeStripWithoutTheValue() {
    Location location = new Location("cloudeko.yaml", 6, 12);

    assertThat(failure(new Artifact("jdk").setUrl("https://example.com/jdk.zip")
        .setStrip(new Literal<>(-7, location))))
        .isInstanceOf(ProjectException.class)
        .hasMessage("cloudeko.yaml:6:12: artifacts.jdk.strip must be 0 or more.")
        .hasMessageNotContaining("-7");
  }

  @Test
  void leavesAnUnknownUrlUnchecked() {
    ArtifactSpecification specification = type.specify(new Artifact("jdk").setUrl(new VariableReference("url")),
        new FakeKeyReader());

    assertThat(specification.getUrl()).isNull();
  }

  @Test
  void readsAndWritesItsAttributesAsJson() {
    JsonObject json = new JsonObject().put("dir", "/artifacts/jdk").put("digest", "sha256:abc");

    ArtifactStatus attributes = type.attributesFromJson(json);

    assertThat(attributes.getDir()).isEqualTo("/artifacts/jdk");
    assertThat(type.toJson(attributes)).isEqualTo(json);
  }
}
