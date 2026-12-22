package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.entry;

import dev.cloudeko.model.ProjectException;
import dev.cloudeko.model.resource.Build;
import dev.cloudeko.model.value.Literal;
import dev.cloudeko.model.value.ValueList;
import dev.cloudeko.model.value.VariableReference;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import dev.cloudeko.runtime.local.BuildType;
import dev.cloudeko.runtime.testing.fake.FakeKeyReader;
import io.vertx.core.json.JsonObject;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class BuildTypeTest {

  private final BuildType type = new BuildType();

  private Build createBuild() {
    return new Build("app").setDir("app").setCommand(List.of("mvn", "-q", "package")).setOutputs(List.of(
        "target/app.jar"));
  }

  private Throwable specifyFailure(Build build) {
    return catchThrowable(() -> type.specify(build, new FakeKeyReader()));
  }

  @Test
  void ownsTheSectionBuildsWithNothingSensitive() {
    assertThat(type.getSection()).isEqualTo("builds");
    assertThat(type.getResourceClass()).isEqualTo(Build.class);
    assertThat(type.getSensitive()).isEmpty();
  }

  @Test
  void readsAndWritesItsAttributesAsJson() {
    JsonObject json = new JsonObject().put("dir", "/project/app").put("key", "sha256:abc").put("digest", "sha256:def");

    BuildStatus status = type.attributesFromJson(json);

    assertThat(status.getDir()).isEqualTo("/project/app");
    assertThat(status.getKey()).isEqualTo("sha256:abc");
    assertThat(status.getDigest()).isEqualTo("sha256:def");
    assertThat(type.toJson(status)).isEqualTo(json);
  }

  @Test
  void leavesAnUnknownAttributeOutOfItsJson() {
    assertThat(type.toJson(new BuildStatus().setDir("/project/app"))).isEqualTo(new JsonObject().put("dir",
        "/project/app"));
  }

  @Nested
  class Specify {

    @Test
    void specifiesEveryKey() {
      FakeKeyReader reader = new FakeKeyReader();
      Build build = createBuild().setPath(List.of("/opt/node/bin"))
          .setEnv("MAVEN_OPTS", new Literal<>("-Xmx1g"))
          .setEnv("CI", new Literal<>("true"))
          .setInputs(List.of(BuildType.DEFAULT_INPUTS, "!README.md"));

      BuildSpecification specification = type.specify(build, reader);

      assertThat(specification.getDir()).isEqualTo("app");
      assertThat(specification.getCommand()).containsExactly("mvn", "-q", "package");
      assertThat(specification.getPath()).containsExactly("/opt/node/bin");
      assertThat(specification.getEnv()).containsExactly(entry("MAVEN_OPTS", "-Xmx1g"), entry("CI", "true"));
      assertThat(specification.getInputs()).containsExactly("$DEFAULT", "!README.md");
      assertThat(specification.getOutputs()).containsExactly("target/app.jar");
      assertThat(reader.getKeys()).containsExactly("command", "outputs", "dir", "path", "env", "inputs");
    }

    @Test
    void hasTheDefaultInputsWithoutInputs() {
      FakeKeyReader reader = new FakeKeyReader();

      BuildSpecification specification = type.specify(createBuild(), reader);

      assertThat(specification.getInputs()).containsExactly(BuildType.DEFAULT_INPUTS);
      assertThat(reader.getKeys()).doesNotContain("inputs");
    }

    @Test
    void hasNoFoldersBeforePathWithoutPath() {
      FakeKeyReader reader = new FakeKeyReader();

      BuildSpecification specification = type.specify(createBuild(), reader);

      assertThat(specification.getPath()).isEmpty();
      assertThat(reader.getKeys()).doesNotContain("path");
    }

    @Test
    void hasAnEmptyEnvWithoutVariables() {
      assertThat(type.specify(createBuild(), new FakeKeyReader()).getEnv()).isEmpty();
    }

    @Test
    void replacesAVariableOfItsEnvThatIsSetTwice() {
      Build build = createBuild().setEnv("CI", new Literal<>("false")).setEnv("CI", new Literal<>("true"));

      assertThat(type.specify(build, new FakeKeyReader()).getEnv()).containsExactly(entry("CI", "true"));
    }

    @Test
    void leavesAnUnknownCommandUnchecked() {
      BuildSpecification specification = type.specify(createBuild().setCommand(new ValueList<String>().add(
          new VariableReference("tool"))), new FakeKeyReader());

      assertThat(specification.getCommand()).isNull();
      assertThat(specification.getDir()).isEqualTo("app");
      assertThat(specification.getOutputs()).containsExactly("target/app.jar");
    }

    @Test
    void leavesUnknownOutputsUnchecked() {
      BuildSpecification specification = type.specify(createBuild().setOutputs(new ValueList<String>().add(
          new VariableReference("jar"))), new FakeKeyReader());

      assertThat(specification.getOutputs()).isNull();
      assertThat(specification.getCommand()).containsExactly("mvn", "-q", "package");
    }
  }

  @Nested
  class Refused {

    @Test
    void failsWithoutADir() {
      assertThat(specifyFailure(new Build("app").setCommand(List.of("mvn")).setOutputs(List.of("target/app.jar"))))
          .isInstanceOf(ProjectException.class)
          .hasMessage("builds.app has no dir.");
    }

    @Test
    void failsWithoutACommand() {
      assertThat(specifyFailure(new Build("app").setDir("app").setOutputs(List.of("target/app.jar"))))
          .isInstanceOf(ProjectException.class)
          .hasMessage("builds.app has no command.");
    }

    @Test
    void failsWithoutOutputs() {
      assertThat(specifyFailure(new Build("app").setDir("app").setCommand(List.of("mvn"))))
          .isInstanceOf(ProjectException.class)
          .hasMessage("builds.app has no outputs.");
    }

    @Test
    void failsOnAnEmptyCommand() {
      assertThat(specifyFailure(createBuild().setCommand(List.of()))).isInstanceOf(ProjectException.class)
          .hasMessage("builds.app.command is empty.");
    }

    @Test
    void failsOnEmptyOutputs() {
      assertThat(specifyFailure(createBuild().setOutputs(List.of()))).isInstanceOf(ProjectException.class)
          .hasMessage("builds.app.outputs is empty.");
    }

    @Test
    void namesTheOutputsWhenTheCommandIsEmptyToo() {
      assertThat(specifyFailure(createBuild().setCommand(List.of()).setOutputs(List.of()))).isInstanceOf(
          ProjectException.class).hasMessage("builds.app.outputs is empty.");
    }
  }
}
