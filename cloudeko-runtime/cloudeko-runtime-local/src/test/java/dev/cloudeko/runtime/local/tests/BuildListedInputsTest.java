package dev.cloudeko.runtime.local.tests;

import static org.assertj.core.api.Assertions.assertThat;

import dev.cloudeko.plan.ChangeAction;
import dev.cloudeko.runtime.local.BuildSpecification;
import dev.cloudeko.runtime.local.BuildStatus;
import dev.cloudeko.runtime.local.BuildType;
import io.vertx.core.Vertx;
import io.vertx.junit5.VertxExtension;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@ExtendWith(VertxExtension.class)
class BuildListedInputsTest {

  private BuildProject project;
  private BuildSpecification specification;

  @BeforeEach
  void createProject(Vertx vertx, @TempDir Path folder) throws IOException, InterruptedException {
    project = new BuildProject(vertx, folder, false).file(".gitignore", "out/\ngenerated/\n")
        .file("app/src/Main.txt", "one")
        .file("app/README.md", "readme")
        .file("app/generated/cache.txt", "cache")
        .git("init", "-q")
        .git("add", ".");
    specification = project.specification("mkdir -p out; cat src/Main.txt > out/main.txt");
  }

  @Nested
  class Negated {

    @Test
    void takesTheFilesOfANegatedGlobOutOfTheDefault() throws TimeoutException, IOException {
      specification.setInputs(List.of(BuildType.DEFAULT_INPUTS, "!README.md"));
      BuildStatus prior = project.apply(specification);
      project.file("app/README.md", "changed readme");

      assertThat(project.plan(specification, prior).getAction()).isNull();
    }

    @Test
    void keepsTheOtherFilesOfTheDefault() throws TimeoutException, IOException {
      specification.setInputs(List.of(BuildType.DEFAULT_INPUTS, "!README.md"));
      BuildStatus prior = project.apply(specification);
      project.file("app/src/Main.txt", "two");

      assertThat(project.plan(specification, prior).getAction()).isEqualTo(ChangeAction.UPDATE);
    }

    @Test
    void takesTheFilesOfANegatedGlobOutOfListedGlobs() throws TimeoutException, IOException {
      specification.setInputs(List.of("src/**", "!src/*.md"));
      project.file("app/src/NOTES.md", "notes");
      BuildStatus prior = project.apply(specification);
      project.file("app/src/NOTES.md", "changed notes");

      assertThat(project.plan(specification, prior).getAction()).isNull();
    }

    @Test
    void choosesNoInputsWithOnlyNegatedGlobs() throws TimeoutException, IOException {
      specification.setInputs(List.of("!README.md"));
      BuildStatus prior = project.apply(specification);
      project.file("app/src/Main.txt", "two").file("app/src/New.txt", "new");

      assertThat(project.plan(specification, prior).getAction()).isNull();
    }
  }

  @Nested
  class Listed {

    @Test
    void replaceTheDefault() throws TimeoutException, IOException {
      specification.setInputs(List.of("src/**"));
      BuildStatus prior = project.apply(specification);
      project.file("app/README.md", "changed readme");

      assertThat(project.plan(specification, prior).getAction()).isNull();
    }

    @Test
    void readTheFilesThatTheirGlobsChoose() throws TimeoutException, IOException {
      specification.setInputs(List.of("src/**"));
      BuildStatus prior = project.apply(specification);
      project.file("app/src/deep/New.txt", "new");

      assertThat(project.plan(specification, prior).getAction()).isEqualTo(ChangeAction.UPDATE);
    }

    @Test
    void readAFileThatGitIgnores() throws TimeoutException, IOException {
      specification.setInputs(List.of("src/**", "generated/**"));
      BuildStatus prior = project.apply(specification);
      project.file("app/generated/cache.txt", "changed cache");

      assertThat(project.plan(specification, prior).getAction()).isEqualTo(ChangeAction.UPDATE);
    }

    @Test
    void addToTheDefault() throws TimeoutException, IOException {
      specification.setInputs(List.of(BuildType.DEFAULT_INPUTS, "generated/**"));
      BuildStatus prior = project.apply(specification);
      project.file("app/generated/cache.txt", "changed cache");
      BuildStatus generated = project.plan(specification, prior).getStatus();
      project.file("app/README.md", "changed readme");

      assertThat(generated.getKey()).isNotEqualTo(prior.getKey());
      assertThat(project.plan(specification, prior).getStatus().getKey()).isNotEqualTo(generated.getKey());
    }

    @Test
    void canChooseNoFile() throws TimeoutException, IOException {
      specification.setInputs(List.of("missing/**"));
      BuildStatus prior = project.apply(specification);
      project.file("app/src/Main.txt", "two");

      assertThat(prior.getKey()).matches("sha256:[0-9a-f]{64}");
      assertThat(project.plan(specification, prior).getAction()).isNull();
    }

    @Test
    void needNoGitWorkTree() throws TimeoutException, IOException {
      project.file("../outside/src/Main.txt", "one");
      specification.setDir("../outside").setInputs(List.of("src/**"));
      BuildStatus prior = project.apply(specification);
      project.file("../outside/src/Main.txt", "two");

      assertThat(project.read("../outside/out/main.txt")).isEqualTo("one");
      assertThat(project.plan(specification, prior).getAction()).isEqualTo(ChangeAction.UPDATE);
    }
  }
}
